"""Local lint (TLG-129) and lint --fix (TLG-108): detekt CLI on the branch's changed Kotlin files, outside the queue.

`build.sh lint --local` and `build.sh lint --fix` call [run]. The queued `build.sh lint` stays the DONE gate; this is
the quick check before it. Same detekt version, config, baselines and formatting plugin as the Gradle detekt task
(build.gradle.kts applyDetekt), so a file gets the same findings. Design: docs/design/TLG-129.md.

Environment:
  SKATE_BUILDER_LINT_JAVA   java command, split on spaces (default: WSL's JDK 17); tests use a fake
  SKATE_BUILDER_DETEKT_DIR  folder of the detekt jars (default <spool>/detekt/<version>), downloaded once and checked
"""
from __future__ import annotations

import fcntl
import hashlib
import os
import re
import shlex
import shutil
import subprocess
import time
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

EXIT_OK, EXIT_FAILED, EXIT_USAGE, EXIT_INFRA = 0, 1, 2, 70

DETEKT_VERSION = "1.23.8"  # gradle/libs.versions.toml `detekt`: keep the two equal
_MAVEN = "https://repo1.maven.org/maven2/io/gitlab/arturbosch/detekt"
# The CLI with its dependencies, and the formatting rule set (ktlint bundled; the same file as the Gradle cache's).
JARS = {
    "cli": (f"detekt-cli-{DETEKT_VERSION}-all.jar",
            f"{_MAVEN}/detekt-cli/{DETEKT_VERSION}/detekt-cli-{DETEKT_VERSION}-all.jar",
            "3afe89a11120303c73c9bdda3d8fe558dd9070a6937d27819ddc04b275381245"),
    "formatting": (f"detekt-formatting-{DETEKT_VERSION}.jar",
                   f"{_MAVEN}/detekt-formatting/{DETEKT_VERSION}/detekt-formatting-{DETEKT_VERSION}.jar",
                   "a18a3f680d232ad746ccec3d5a251776ce39131b395c455b92e1bb0a9e8fb6ba"),
}
CONFIG = "config/detekt/detekt.yml"
# --fix's first pass: autocorrect the formatting rules, without ktlint's Indentation (its autocorrect crashes on the
# root Main.kt, QA-61). The second pass runs the plain config, so Indentation findings are still reported.
FIX_OVERLAY = "formatting:\n  autoCorrect: true\n  Indentation:\n    active: false\n"

# build.sh module name -> (folder, detekt source folders): what applyDetekt in build.gradle.kts lints in each project.
_JVM_SOURCES = ("src/main/kotlin", "src/test/kotlin", "src/testFixtures/kotlin", "src/main/java", "src/test/java")
MODULES = {
    "root": ("", _JVM_SOURCES),
    "engine-runtime": ("engine-runtime", _JVM_SOURCES),
    "engine-desktop": ("engine-desktop", _JVM_SOURCES),
    "tools:cli": ("tools/cli", _JVM_SOURCES),
    "tools:mcp": ("tools/mcp", _JVM_SOURCES),
    "guards": ("guards", _JVM_SOURCES),
    "services:online": ("services/online", ("src/main/kotlin", "src/test/kotlin")),  # TLG-140: an included build
    "android": ("android", ("src/main/kotlin", "src/test/kotlin", "src/androidTest/kotlin")),
}
KOTLIN_EXTS = (".kt", ".kts")


def module_of(path: str) -> str | None:
    """The module whose detekt sources hold [path] (worktree-relative, '/'), or None when no detekt run lints it."""
    if not path.endswith(KOTLIN_EXTS) or "/build/" in "/" + path:
        return None
    for name, (folder, sources) in MODULES.items():
        prefix = folder + "/" if folder else ""
        for src in sources:
            if path.startswith(prefix + src + "/"):
                return name
    return None


def changed_kotlin(worktree: Path, base: str) -> tuple[str, list[str]]:
    """(merge base, the .kt/.kts files changed since the merge base of [base] and HEAD: commits, working tree and
    untracked). Names only, limited by a pathspec, and the two git calls run at once: a full diff of the working tree
    stats every file, 5 to 7 s on /mnt/c; this takes about 3 s. Raises ValueError without a merge base."""
    mb = subprocess.run(["git", "merge-base", base, "HEAD"], cwd=worktree, capture_output=True, text=True)
    if mb.returncode != 0 or not mb.stdout.strip():
        raise ValueError(f"no merge base between '{base}' and HEAD (is '{base}' a branch or commit?)")
    sha = mb.stdout.strip()
    spec = ["--", "*.kt", "*.kts"]
    calls = [["git", "diff", "--name-only", "--no-renames", "-z", sha] + spec,
             ["git", "ls-files", "--others", "--exclude-standard", "-z"] + spec]
    procs = [subprocess.Popen(c, cwd=worktree, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True)
             for c in calls]
    files: list[str] = []
    for proc in procs:
        stdout, _ = proc.communicate()
        files += [f for f in stdout.split("\0") if f]
    return sha, list(dict.fromkeys(files))


def module_files(worktree: Path, module: str) -> list[str]:
    """Every Kotlin source file of [module] (--all)."""
    folder, sources = MODULES[module]
    found: list[str] = []
    for src in sources:
        base = worktree / folder / src
        if base.is_dir():
            found += [p.relative_to(worktree).as_posix() for p in sorted(base.rglob("*"))
                      if p.suffix in KOTLIN_EXTS and p.is_file()]
    return [f for f in found if module_of(f) == module]


def java_cmd() -> list[str] | None:
    raw = os.environ.get("SKATE_BUILDER_LINT_JAVA")
    if raw:
        return shlex.split(raw)
    preferred = Path("/usr/lib/jvm/java-17-openjdk-amd64/bin/java")
    if preferred.is_file():
        return [str(preferred)]
    for p in sorted(Path("/usr/lib/jvm").glob("*17*/bin/java")):
        return [str(p)]
    found = shutil.which("java")
    return [found] if found else None


def jar_dir(spool: Path) -> Path:
    raw = os.environ.get("SKATE_BUILDER_DETEKT_DIR")
    return Path(raw) if raw else spool / "detekt" / DETEKT_VERSION


def ensure_jars(folder: Path, out, fetch=None) -> dict[str, Path]:
    """The detekt jars in [folder], downloading the missing ones and checking their SHA-256 before they are moved into
    place (a file that is there was checked). Raises OSError on a failed download or a checksum mismatch."""
    fetch = fetch or (lambda url: urllib.request.urlopen(url, timeout=120).read())
    folder.mkdir(parents=True, exist_ok=True)
    paths = {k: folder / name for k, (name, _, _) in JARS.items()}
    if all(p.is_file() for p in paths.values()):
        return paths
    with open(folder / ".lock", "w") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)  # one agent downloads, the others wait and find the jars there
        for key, (name, url, sha) in JARS.items():
            if paths[key].is_file():
                continue
            out(f"lint --local: downloading {name} (once, into {folder})")
            data = fetch(url)
            got = hashlib.sha256(data).hexdigest()
            if got != sha:
                raise OSError(f"{name} from {url} has SHA-256 {got}, expected {sha}; not used")
            tmp = folder / f".{name}.{os.getpid()}.tmp"
            tmp.write_bytes(data)
            os.replace(tmp, paths[key])
    return paths


def detekt_args(worktree: Path, module: str, files: list[str], jars: dict[str, Path], overlay: Path | None) -> list[str]:
    folder = MODULES[module][0]
    config = str(worktree / CONFIG) + (f",{overlay}" if overlay else "")
    args = ["-jar", str(jars["cli"]), "--input", ",".join(str(worktree / f) for f in files), "--config", config,
            "--build-upon-default-config", "--jvm-target", "17", "--parallel", "--plugins", str(jars["formatting"])]
    baseline = worktree / folder / "detekt-baseline.xml"
    if baseline.is_file():
        args += ["--baseline", str(baseline)]
    if overlay:
        args.append("--auto-correct")
    return args


def _relative(line: str, worktree: Path) -> str:
    prefix = str(worktree) + "/"
    return line[len(prefix):] if line.startswith(prefix) else line


def run_detekt(java: list[str], worktree: Path, module: str, files: list[str], jars: dict[str, Path],
               finding: re.Pattern, overlay: Path | None = None) -> tuple[int, list[str], list[str]]:
    """(detekt's exit code, its finding lines worktree-relative, its error output's first lines). [finding] matches a
    finding line: builder.LINT_FINDING, the pattern the queued result uses."""
    proc = subprocess.run(java + detekt_args(worktree, module, files, jars, overlay), cwd=worktree,
                          capture_output=True, text=True, errors="replace")
    findings = [_relative(ln.rstrip(), worktree) for ln in proc.stdout.splitlines() if finding.match(ln.rstrip())]
    errors = [ln for ln in (proc.stderr or "").splitlines() if ln.strip()][:6]
    return proc.returncode, findings, errors


def _digest(path: Path) -> str:
    try:
        return hashlib.sha256(path.read_bytes()).hexdigest()
    except OSError:
        return ""


def select_files(worktree: Path, changed: list[str], named: list[str], module: str,
                 all_files: bool) -> tuple[dict[str, list[str]], list[str]]:
    """({module: files to lint}, refusals). Named files must be detekt sources; changed files outside them are skipped
    (the queued run does not lint them either)."""
    refusals: list[str] = []
    if all_files:
        mods = [module] if module else list(MODULES)
        picked = [f for m in mods for f in module_files(worktree, m)]
    elif named:
        picked = []
        for f in named:
            rel = Path(f)
            rel = rel.resolve().relative_to(worktree.resolve()) if rel.is_absolute() else rel
            rel_s = rel.as_posix()
            if module_of(rel_s) is None:
                refusals.append(f"{f} is not in a module's detekt sources (src/main|test|testFixtures/kotlin, src/main|test/java)")
            elif not (worktree / rel_s).is_file():
                refusals.append(f"{f} does not exist")
            else:
                picked.append(rel_s)
    else:
        picked = [f for f in changed if module_of(f) and (worktree / f).is_file()]
    groups: dict[str, list[str]] = {}
    for f in dict.fromkeys(picked):
        if "," in f:
            refusals.append(f"{f}: detekt's --input splits on commas")
            continue
        m = module_of(f)
        if m and (not module or m == module):
            groups.setdefault(m, []).append(f)
    return groups, refusals


def run(worktree: Path, spool: Path, groups: dict[str, list[str]], fix: bool, scope: str, finding: re.Pattern,
        out=print) -> int:
    """Lints [groups] ({module: files}), one detekt per module in parallel; with [fix], autocorrects first."""
    gate = ("the queued build.sh lint" + (f" --module {next(iter(groups))}" if len(groups) == 1 else "")
            + " stays the DONE gate")
    total = sum(len(v) for v in groups.values())
    if not total:
        out(f"lint --local: no Kotlin file in a module's detekt sources {scope}; nothing to lint ({gate})")
        return EXIT_OK
    java = java_cmd()
    if not java:
        out("lint --local: no java in WSL (install openjdk-17-jre-headless); use the queued build.sh lint")
        return EXIT_INFRA
    try:
        jars = ensure_jars(jar_dir(spool), out)
    except OSError as e:
        out(f"lint --local: detekt jars unavailable: {e}; use the queued build.sh lint")
        return EXIT_INFRA
    out(f"lint --{'fix' if fix else 'local'}: {total} Kotlin file(s) {scope}: "
        + ", ".join(f"{m} {len(fs)}" for m, fs in groups.items()))
    start = time.monotonic()
    fixed: list[str] = []
    if fix:
        overlay = jars["cli"].parent / f".fix-{os.getpid()}.yml"
        overlay.write_text(FIX_OVERLAY)
        before = {f: _digest(worktree / f) for fs in groups.values() for f in fs}
        try:
            with ThreadPoolExecutor(max_workers=len(groups)) as pool:
                passes = list(pool.map(lambda m: run_detekt(java, worktree, m, groups[m], jars, finding, overlay), groups))
        finally:
            overlay.unlink(missing_ok=True)
        for (code, _, errors), m in zip(passes, groups):
            if code not in (0, 2):
                out(f"lint --fix: autocorrect failed in {m} (detekt exit {code}); files left as detekt wrote them")
                for ln in errors:
                    out(f"  {ln}")
        fixed = [f for f, d in before.items() if _digest(worktree / f) != d]
    with ThreadPoolExecutor(max_workers=len(groups)) as pool:
        results = list(pool.map(lambda m: run_detekt(java, worktree, m, groups[m], jars, finding), groups))
    status = EXIT_OK
    findings: list[str] = []
    for (code, lines, errors), m in zip(results, groups):
        findings += lines
        if code == 2 or lines:
            status = EXIT_FAILED
        elif code != 0:
            # 1: detekt failed on a file (a syntax error gives a stack trace); 3: invalid config
            status = EXIT_FAILED
            out(f"lint --local: detekt failed in {m} (exit {code}), often a file that does not parse:")
            for ln in errors:
                out(f"  {ln}")
    for f in fixed:
        out(f"fixed: {f}")
    for ln in findings:
        out(ln)
    took = time.monotonic() - start
    files_hit = len({ln.split(":", 1)[0] for ln in findings})
    summary = f"{len(findings)} finding(s) in {files_hit} file(s)" if findings else "no finding"
    if fix:
        summary = f"fixed {len(fixed)} file(s); {summary} left"
    out(f"lint --{'fix' if fix else 'local'}: {summary} ({took:.1f} s); {gate}")
    return status
