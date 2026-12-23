"""Local lint (TLG-129) and lint --fix (TLG-108): detekt CLI on the branch's changed Kotlin files, outside the queue.

`build.sh lint --local` and `build.sh lint --fix` call [run]. The queued `build.sh lint` stays the DONE gate; this is
the quick check before it. Same detekt version, config, baselines and formatting plugin as the Gradle detekt task
(build.gradle.kts applyDetekt), so a file gets the same findings. Design: docs/design/TLG-129.md.

TLG-159: [revived] tells an old finding the branch's edit brought back (the baseline keys a finding on the code's text)
from a new one, for these runs and for the queued lint's result; the mark never waives it. --fix keeps only the
corrections that touch a line changed since the merge base ([keep_changed]).

TLG-169 (CPU): detekt runs with a class archive and JVM flags for short runs ([jvm_flags]), and only on files whose
result is not in the [Cache].

Environment:
  SKATE_BUILDER_LINT_JAVA   java command, split on spaces (default: WSL's JDK 17); tests use a fake
  SKATE_BUILDER_DETEKT_DIR  folder of the detekt jars (default <spool>/detekt/<version>), downloaded once and checked
"""
from __future__ import annotations

import difflib
import fcntl
import hashlib
import html
import os
import re
import shlex
import shutil
import subprocess
import tempfile
import threading
import time
import urllib.request
from collections import Counter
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
GIT = str(Path(__file__).resolve().parent / "shims" / "git")
KOTLIN_EXTS = (".kt", ".kts")

C1_MAX_FILES = 150  # above this the full compiler earns its CPU back (equal at 339 files, docs/design/TLG-129.md)
CACHE_DAYS = 14

DROPPED_MAX = 20  # line numbers listed per file whose corrections --fix dropped
REVIVED_MARK = " (revived)"
REVIVED_NOTE = ("(revived): detekt-baseline.xml holds this rule for this file under a text your branch changed, so an old "
                "finding came back. It still fails: fix it, never rewrite the baseline")
# Rules about one line of text: their finding on a line the branch did not change is always an old one. detekt can key
# them on a neighbour's text (a long line under a comment is just `Foo$val`), which the entry's text cannot show.
LINE_RULES = {"MaxLineLength"}
# The two forms builder.LINT_FINDING accepts: `<file>:<line>:<col>: <message> [<Rule>]`, `<Rule> - ... at <file>:<line>:<col>`
_FINDING_PARTS = (re.compile(r"^(?P<path>.*?\.kts?):(?P<line>\d+):\d+: .* \[(?P<rule>\w+)\]$"),
                  re.compile(r"^\s*(?P<rule>\w+) - .* at (?P<path>\S.*?\.kts?):(?P<line>\d+):\d+"))
_BASELINE_ID = re.compile(r"<ID>(\w+):(.*?\.kts?)\$(.*?)</ID>", re.S)
_HUNK = re.compile(r"^@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@", re.M)
_BRACKETS = {"(": ("()", 1), ")": ("()", -1), "[": ("[]", 1), "]": ("[]", -1), "{": ("{}", 1), "}": ("{}", -1)}


def module_of(path: str) -> str | None:
    """The module whose detekt sources hold [path] (worktree-relative, '/'), or None when no detekt run lints it."""
    if not path.endswith(KOTLIN_EXTS):
        return None
    for name, (folder, sources) in MODULES.items():
        prefix = folder + "/" if folder else ""
        for src in sources:
            if path.startswith(prefix + src + "/"):
                return name
    return None


def merge_base(worktree: Path, base: str) -> str:
    mb = subprocess.run(["git", "merge-base", base, "HEAD"], cwd=worktree, capture_output=True, text=True)
    if mb.returncode != 0 or not mb.stdout.strip():
        raise ValueError(f"no merge base between '{base}' and HEAD (is '{base}' a branch or commit?)")
    return mb.stdout.strip()


def changed_kotlin(worktree: Path, base: str) -> tuple[str, list[str]]:
    """(merge base, the .kt/.kts files changed since the merge base of [base] and HEAD: commits, working tree and
    untracked). Names only, limited by a pathspec, and the two git calls run at once: a full diff of the working tree
    stats every file, 5 to 7 s on /mnt/c; this takes about 3 s. Raises ValueError without a merge base."""
    sha = merge_base(worktree, base)
    spec = ["--", "*.kt", "*.kts"]
    calls = [[GIT, "diff", "--name-only", "--no-renames", "-z", sha] + spec,
             [GIT, "ls-files", "--others", "--exclude-standard", "-z"] + spec]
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


# ------------------------------------------------------------------------------------- the merge base's text (TLG-159)

def _text(data: bytes) -> str:
    return data.decode("utf-8", "surrogateescape")


def _lines(text: str) -> list[str]:
    """[text]'s lines with their line ends, split on \\n only (as detekt counts them)."""
    return re.findall(r"[^\n]*\n|[^\n]+", text)


def base_texts(worktree: Path, sha: str, files: list[str]) -> dict[str, str]:
    """{file: its text at commit [sha]}. A file that is not there but was moved keeping its name (and its module, so
    its baseline entries still apply) gets the text of its old path; a new file is left out."""
    texts, missing = _blobs(worktree, sha, {f: f for f in files})
    if missing:
        listed = subprocess.run(["git", "ls-tree", "-r", "--name-only", "-z", sha], cwd=worktree, capture_output=True)
        names = {Path(f).name for f in missing}
        gone = [p for p in _text(listed.stdout).split("\0")
                if p.rsplit("/", 1)[-1] in names and not (worktree / p).exists()]
        moved = {}
        for f in missing:
            old = [p for p in gone if Path(p).name == Path(f).name and module_of(p) == module_of(f)]
            if len(old) == 1:
                moved[f] = old[0]
        texts.update(_blobs(worktree, sha, moved)[0])
    return texts


def _blobs(worktree: Path, sha: str, paths: dict[str, str]) -> tuple[dict[str, str], list[str]]:
    """({key: text of paths[key] at [sha]}, the keys whose path is not there)."""
    if not paths:
        return {}, []
    asked = "".join(f"{sha}:{p}\n" for p in paths.values()).encode("utf-8", "surrogateescape")
    data = subprocess.run(["git", "cat-file", "--batch"], cwd=worktree, input=asked, capture_output=True,
                          check=True).stdout
    texts: dict[str, str] = {}
    missing: list[str] = []
    at = 0
    for key in paths:
        end = data.index(b"\n", at)
        header = data[at:end]
        at = end + 1
        if header.endswith(b" missing"):
            missing.append(key)
            continue
        size = int(header.rsplit(b" ", 1)[1])
        texts[key] = _text(data[at:at + size])
        at += size + 1
    return texts, missing


def _hunks(a: list[str], b: list[str]) -> list[tuple[int, int, int, int]]:
    """The differences of two line lists as (a start, a end, b start, b end), 0-based, end exclusive."""
    if a == b:
        return []
    with tempfile.TemporaryDirectory(prefix="skate-lint-") as tmp:
        for name, lines in (("a", a), ("b", b)):
            (Path(tmp) / name).write_bytes("".join(ln + "\n" for ln in lines).encode("utf-8", "surrogateescape"))
        proc = subprocess.run(["git", "diff", "--no-index", "-U0", "--text", "--no-color", "--no-ext-diff",
                               "--no-textconv", "a", "b"], cwd=tmp, capture_output=True)
    if proc.returncode not in (0, 1):
        raise OSError(f"git diff --no-index failed: {_text(proc.stderr).strip()[:200]}")
    found = []
    for a_at, a_n, b_at, b_n in _HUNK.findall(_text(proc.stdout)):
        an, bn = int(a_n or 1), int(b_n or 1)
        a1, b1 = int(a_at) - (an > 0), int(b_at) - (bn > 0)  # an empty side names the line before it
        found.append((a1, a1 + an, b1, b1 + bn))
    return found


def changed_lines(base: str | None, text: str) -> set[int]:
    """The 0-based lines of [text] that are not in [base]; every line without a base. Line ends do not count."""
    lines = [ln.rstrip("\r\n") for ln in _lines(text)]
    if base is None:
        return set(range(len(lines)))
    return {i for _, _, b1, b2 in _hunks([ln.rstrip("\r\n") for ln in _lines(base)], lines) for i in range(b1, b2)}


# -------------------------------------------------------------------------------------------- revived findings (TLG-159)

def finding_parts(finding: str) -> tuple[str, int, str] | None:
    """(path, line, rule) of a finding line."""
    for pattern in _FINDING_PARTS:
        m = pattern.match(finding)
        if m:
            return m["path"], int(m["line"]), m["rule"]
    return None


def baseline_entries(worktree: Path, module: str) -> dict[tuple[str, str], list[str]]:
    """{(rule, file name): the texts [module]'s baseline keys its findings on}."""
    try:
        xml = (worktree / MODULES[module][0] / "detekt-baseline.xml").read_text(encoding="utf-8")
    except OSError:
        return {}
    entries: dict[tuple[str, str], list[str]] = {}
    for rule, name, text in _BASELINE_ID.findall(xml):
        entries.setdefault((rule, html.unescape(name)), []).append(html.unescape(text))
    return entries


def _searchable(text: str, file: str) -> tuple[str, str]:
    """[text] as detekt writes it in a signature (white space runs as one space), and `<package>.<file name>`, which
    keys the findings on a whole file."""
    package = re.search(r"^\s*package\s+([\w.`]+)", text, re.M)
    return re.sub(r"\s+", " ", text), f"{package[1] if package else ''}.{Path(file).name}"


def _count(part: str, source: tuple[str, str]) -> int:
    text, whole_file = source
    if part == whole_file:
        return 1
    if part not in text:
        return 0
    before = r"(?<!\w)" if re.match(r"\w", part) else ""
    after = r"(?!\w)" if re.search(r"\w$", part) else ""
    return len(re.findall(before + re.escape(part) + after, text))


def _entry_gone(entry: str, base: tuple[str, str], now: tuple[str, str]) -> bool:
    """Whether the branch removed or changed the code a baseline entry is keyed on: `<Outer.Class>$<text>` or `<text>`."""
    owner = re.match(r"([\w.]+)\$", entry)
    parts = owner[1].split(".") + [entry[owner.end():]] if owner else [entry]
    for part in (re.sub(r"\s+", " ", p).strip() for p in parts):
        if not part:
            continue
        before, after = _count(part, base), _count(part, now)
        # A lone word (`fun`, a class name) says nothing until its last use is gone
        if before and (after < before if re.search(r"\w\W+\w", part) else not after):
            return True
    return False


def revived(worktree: Path, sha: str, findings: list[tuple[str, int, str] | None]) -> list[bool]:
    """For each finding (worktree-relative path, line, rule), whether it is an old one the branch brought back: the
    module's baseline holds the rule for the file, and since [sha] the branch changed the text of such an entry (or,
    for a LINE_RULES rule, not the finding's own line). A new finding of the same rule beside such an edit is marked
    too: nothing tells them apart."""
    baselines: dict[str, dict[tuple[str, str], list[str]]] = {}
    held: dict[int, list[str]] = {}
    for i, parts in enumerate(findings):
        module = module_of(parts[0]) if parts else None
        if module is None:
            continue
        if module not in baselines:
            baselines[module] = baseline_entries(worktree, module)
        entries = baselines[module].get((parts[2], Path(parts[0]).name))
        if entries:
            held[i] = entries
    files = list(dict.fromkeys(findings[i][0] for i in held))
    texts = base_texts(worktree, sha, files)
    marks = [False] * len(findings)
    now: dict[str, tuple[str, str]] = {}
    before: dict[str, tuple[str, str]] = {}
    changed: dict[str, set[int]] = {}
    for i, entries in held.items():
        file, line, rule = findings[i]
        if file not in texts:
            continue
        if file not in now:
            text = _text((worktree / file).read_bytes())
            now[file], before[file] = _searchable(text, file), _searchable(texts[file], file)
            changed[file] = changed_lines(texts[file], text)
        marks[i] = (rule in LINE_RULES and line - 1 not in changed[file]
                    or any(_entry_gone(e, before[file], now[file]) for e in entries))
    return marks


# ------------------------------------------------------------------------------- --fix on the changed lines only (TLG-159)

Atom = tuple[int, int, int, int]


def _atoms(a: list[str], b: list[str]) -> list[Atom]:
    """The corrections from [a] to [b], as small as they can be applied: a hunk of neighbouring lines is split into
    its lines where nothing moved from one line to another."""
    atoms: list[Atom] = []
    for a1, a2, b1, b2 in _hunks(a, b):
        bare_a, bare_b = (["".join(ln.split()) for ln in part] for part in (a[a1:a2], b[b1:b2]))
        for tag, i1, i2, j1, j2 in difflib.SequenceMatcher(None, bare_a, bare_b, autojunk=False).get_opcodes():
            i1, i2, j1, j2 = i1 + a1, i2 + a1, j1 + b1, j2 + b1
            pairs = list(zip(range(i1, i2), range(j1, j2)))
            if tag == "equal" or (tag == "replace" and i2 - i1 == j2 - j1 and _in_place(a, b, pairs)):
                atoms += [(i, i + 1, j, j + 1) for i, j in pairs if a[i] != b[j]]
            else:
                atoms.append((i1, i2, j1, j2))
    return atoms


def _in_place(a: list[str], b: list[str], pairs: list[tuple[int, int]]) -> bool:
    """Whether each line pair is a correction of its own: no punctuation left one line for another."""
    signs: dict[str, set[bool]] = {}
    for i, j in pairs:
        delta = Counter(re.sub(r"[\w\s]", "", b[j]))
        delta.subtract(re.sub(r"[\w\s]", "", a[i]))
        for char, n in delta.items():
            if n:
                signs.setdefault(char, set()).add(n > 0)
    return all(len(s) == 1 for s in signs.values())


def _groups(a: list[str], b: list[str], atoms: list[Atom]) -> list[int]:
    """A group number per atom: atoms that only make sense together (a line moved from one to the other, such as a
    sorted import; a bracket opened in one and closed in the other) share one."""
    group = list(range(len(atoms)))

    def join(i: int, j: int) -> None:
        old, new = group[j], group[i]
        for k, g in enumerate(group):
            if g == old:
                group[k] = new

    removed: dict[str, list[int]] = {}
    added: dict[str, list[int]] = {}
    for n, (a1, a2, b1, b2) in enumerate(atoms):
        for lines, into in ((a[a1:a2], removed), (b[b1:b2], added)):
            for line in {ln.strip() for ln in lines if re.search(r"\w", ln)}:
                into.setdefault(line, []).append(n)
    for line in removed.keys() & added.keys():
        linked = removed[line] + added[line]
        for n in linked[1:]:
            join(linked[0], n)
    open_since, balance = 0, Counter()
    for n, (a1, a2, b1, b2) in enumerate(atoms):
        if not any(balance.values()):
            open_since, balance = n, Counter()
        for lines, sign in ((b[b1:b2], 1), (a[a1:a2], -1)):
            for char in "".join(lines):
                if char in _BRACKETS:
                    kind, step = _BRACKETS[char]
                    balance[kind] += sign * step
        if n != open_since:
            join(open_since, n)
    return group


def _touches(a: list[str], b: list[str], atom: Atom, changed: set[int]) -> bool:
    """Whether a correction is on a changed line. An inserted line is when a line beside it is, unless it only closes
    a bracket (its group's other corrections decide)."""
    a1, a2, b1, b2 = atom
    if a2 > a1:
        return any(i in changed for i in range(a1, a2))
    inserted = "".join(b[b1:b2]).replace("\x01", "")
    return bool(re.search(r"\w", inserted) or not inserted.strip()) and (a1 - 1 in changed or a1 in changed)


def keep_changed(before: str, after: str, changed: set[int]) -> tuple[str, list[tuple[int, int]]]:
    """([before] with only the corrections of [after] that touch a line of [changed], the (first, last) 1-based lines
    of the result the dropped ones would have rewritten). Every other byte of [before] stays, line ends included."""
    a, b = _lines(before), _lines(after)
    # \x01 marks a last line without a line end, so that FinalNewline's correction shows
    ka, kb = ([ln.rstrip("\r\n") + ("" if ln.endswith("\n") else "\x01") for ln in lines] for lines in (a, b))
    atoms = _atoms(ka, kb)
    groups = _groups(ka, kb, atoms)
    kept = {g for g, atom in zip(groups, atoms) if _touches(ka, kb, atom, changed)}
    out: list[str] = []
    dropped: list[tuple[int, int]] = []
    at = 0
    for g, (a1, a2, b1, b2) in zip(groups, atoms):
        out += a[at:a1]
        at = a2
        if g in kept:
            near = a[a1] if a1 < len(a) and a[a1].endswith("\n") else a[a1 - 1] if a1 else ""
            eol = "\r\n" if near.endswith("\r\n") else "\n"
            out += [ln.rstrip("\r\n") + (eol if ln.endswith("\n") else "") for ln in b[b1:b2]]
        else:
            dropped.append((len(out) + 1, len(out) + max(1, a2 - a1)))
            out += a[a1:a2]
    out += a[at:]
    return "".join(out), dropped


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


def jvm_flags(java: list[str], folder: Path, files: int) -> list[str]:
    """Flags that cut a short detekt run's CPU by about 70%: one GC thread, only the quick compiler (up to C1_MAX_FILES),
    and the JVM's archive of detekt's loaded classes in [folder], which the first run writes. The archive's name holds
    the JVM's and the jar's identity: a JVM ignores another one's archive. SKATE_BUILDER_LINT_JAVA is run as given."""
    if os.environ.get("SKATE_BUILDER_LINT_JAVA"):
        return []
    flags = ["-XX:+UseSerialGC"] + (["-XX:TieredStopAtLevel=1"] if files <= C1_MAX_FILES else [])
    try:
        binary = Path(shutil.which(java[0]) or java[0]).resolve()
        ids = [(str(p), p.stat().st_size, p.stat().st_mtime_ns)
               for p in (binary.parent.parent / "lib/server/libjvm.so", folder / JARS["cli"][0])]
    except OSError:
        return flags
    archive = folder / f"classes-{hashlib.sha256(repr(ids).encode()).hexdigest()[:16]}.jsa"
    if archive.is_file():
        return flags + [f"-XX:SharedArchiveFile={archive}", "-Xshare:auto", "-Xlog:disable", "-Xlog:all=error:stderr"]
    return flags + [f"-XX:ArchiveClassesAtExit={archive}.{os.getpid()}.{threading.get_ident()}.tmp",
                    "-Xlog:disable", "-Xlog:all=error:stderr"]


def keep_archive(flags: list[str]) -> None:
    """Moves the class archive a run with [flags] wrote into place, and deletes those of other JVMs and of killed runs.
    Runs that write one at the same time leave one of them."""
    for flag in flags:
        if flag.startswith("-XX:ArchiveClassesAtExit="):
            written = Path(flag.split("=", 1)[1])
            archive = written.with_name(written.name.split(".jsa", 1)[0] + ".jsa")
            try:
                os.replace(written, archive)
            except OSError:
                continue  # detekt wrote none, or another run was first
            for old in archive.parent.glob("classes-*.jsa*"):
                if old != archive:
                    old.unlink(missing_ok=True)


class Cache:
    """What detekt said about a file, kept in <spool>/lint-cache under a hash of all it depends on: the detekt version,
    the config, the module's baseline, the file's path and its bytes. detekt runs without type resolution here, so a
    file's findings do not depend on the other files. Shared by the worktrees."""

    def __init__(self, folder: Path, worktree: Path):
        self.folder = folder
        self.worktree = worktree
        self.config = (worktree / CONFIG).read_bytes() if (worktree / CONFIG).is_file() else b""
        self.baselines: dict[str, bytes] = {}

    def key(self, kind: str, module: str, file: str, data: bytes) -> str:
        """[kind]: "report" (the value is the finding lines) or "fix" (the corrected bytes)."""
        if module not in self.baselines:
            baseline = self.worktree / MODULES[module][0] / "detekt-baseline.xml"
            self.baselines[module] = baseline.read_bytes() if baseline.is_file() else b""
        rules = [self.config, FIX_OVERLAY.encode()] if kind == "fix" else [self.config, self.baselines[module]]
        digest = hashlib.sha256()
        for part in [DETEKT_VERSION.encode(), kind.encode(), *rules, file.encode("utf-8", "surrogateescape"), data]:
            digest.update(b"%d:" % len(part) + part)
        return digest.hexdigest()

    def get(self, key: str) -> bytes | None:
        path = self.folder / key
        try:
            data = path.read_bytes()
            os.utime(path)
            return data
        except OSError:
            return None

    def put(self, entries: dict[str, bytes]) -> None:
        """A cache that cannot be written only costs the next run its time."""
        try:
            self.folder.mkdir(parents=True, exist_ok=True)
            for key, data in entries.items():
                tmp = self.folder / f".{key}.{os.getpid()}.{threading.get_ident()}.tmp"
                tmp.write_bytes(data)
                os.replace(tmp, self.folder / key)
            oldest = time.time() - CACHE_DAYS * 86400
            for entry in os.scandir(self.folder):
                if entry.stat().st_mtime < oldest:
                    os.unlink(entry.path)
        except OSError:
            pass


def detekt_args(worktree: Path, module: str, files: list[str], jars: dict[str, Path], overlay: Path | None,
                sources: Path | None = None) -> list[str]:
    """[sources]: the folder [files] are in, when it is not [worktree] (--fix corrects copies)."""
    folder = MODULES[module][0]
    config = str(worktree / CONFIG) + (f",{overlay}" if overlay else "")
    args = ["-jar", str(jars["cli"]), "--input", ",".join(str((sources or worktree) / f) for f in files), "--config", config,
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
               finding: re.Pattern, overlay: Path | None = None,
               sources: Path | None = None) -> tuple[int, list[str], list[str]]:
    """(detekt's exit code, its finding lines worktree-relative, its error output's first lines). [finding] matches a
    finding line: builder.LINT_FINDING, the pattern the queued result uses."""
    flags = jvm_flags(java, jars["cli"].parent, len(files))
    jar, *options = detekt_args(worktree, module, files, jars, overlay, sources)[1:]
    # TLG-170: --input is one argument, and Linux takes at most 128 KiB in one, about 1,000 files. detekt reads its
    # arguments from an @file, one per line.
    with tempfile.NamedTemporaryFile("w", prefix="skate-lint-args-", encoding="utf-8", errors="surrogateescape") as f:
        f.write("".join(o + "\n" for o in options))
        f.flush()
        proc = subprocess.run([*java, *flags, "-jar", jar, f"@{f.name}"], cwd=worktree, capture_output=True, text=True,
                              errors="replace")
    keep_archive(flags)
    findings = [_relative(ln.rstrip(), worktree) for ln in proc.stdout.splitlines() if finding.match(ln.rstrip())]
    errors = [ln for ln in (proc.stderr or "").splitlines() if ln.strip()][:6]
    return proc.returncode, findings, errors


def report(java: list[str], worktree: Path, module: str, files: list[str], jars: dict[str, Path],
           finding: re.Pattern, cache: Cache) -> tuple[int, list[str], list[str], int]:
    """[run_detekt] on the files of [files] the cache does not know, plus what it holds of the others: (exit code,
    finding lines, error lines, the number of files detekt read)."""
    keys = {f: cache.key("report", module, f, (worktree / f).read_bytes()) for f in files}
    known = {f: cache.get(k) for f, k in keys.items()}
    findings = [ln for data in known.values() if data for ln in _text(data).split("\n")]
    todo = [f for f in files if known[f] is None]
    if not todo:
        return EXIT_OK, findings, [], 0
    code, found, errors = run_detekt(java, worktree, module, todo, jars, finding)
    per_file: dict[str, list[str]] = {f: [] for f in todo}
    for ln in found:
        parts = finding_parts(ln)
        per_file.setdefault(parts[0] if parts else "", []).append(ln)
    # Kept only when detekt read every file and each finding names one of them
    if code == (2 if found else 0) and len(per_file) == len(todo):
        cache.put({keys[f]: "\n".join(lines).encode("utf-8", "surrogateescape") for f, lines in per_file.items()
                   if cache.key("report", module, f, (worktree / f).read_bytes()) == keys[f]})  # not edited meanwhile
    return code, findings + found, errors, len(todo)


def autocorrect(java: list[str], worktree: Path, groups: dict[str, list[str]], jars: dict[str, Path],
                finding: re.Pattern, sha: str, out, cache: Cache) -> tuple[list[str], dict[str, list[tuple[int, int]]]]:
    """--fix's first pass: detekt corrects copies of the files, then each file gets the corrections on the lines
    changed since [sha]. Returns (the files changed, {file: the lines of its dropped corrections})."""
    files = [f for fs in groups.values() for f in fs]
    with tempfile.TemporaryDirectory(prefix="skate-lint-fix-") as tmp:
        copies = Path(tmp) / "src"
        overlay = Path(tmp) / "fix.yml"
        overlay.write_text(FIX_OVERLAY)
        before = {f: (worktree / f).read_bytes() for f in files}
        keys = {f: cache.key("fix", m, f, before[f]) for m, fs in groups.items() for f in fs}
        corrected = {f: data for f, k in keys.items() if (data := cache.get(k)) is not None}
        todo = {m: rest for m, fs in groups.items() if (rest := [f for f in fs if f not in corrected])}
        for f in (f for fs in todo.values() for f in fs):
            (copies / f).parent.mkdir(parents=True, exist_ok=True)
            (copies / f).write_bytes(before[f])
        with ThreadPoolExecutor(max_workers=max(1, len(todo))) as pool:
            passes = list(pool.map(lambda m: run_detekt(java, worktree, m, todo[m], jars, finding, overlay, copies),
                                   todo))
        for (code, _, errors), m in zip(passes, todo):
            result = {f: (copies / f).read_bytes() for f in todo[m]}
            corrected.update(result)
            if code not in (0, 2):
                out(f"lint --fix: autocorrect failed in {m} (detekt exit {code}); some files may be uncorrected")
                for ln in errors:
                    out(f"  {ln.replace(str(copies) + '/', '')}")
            else:
                cache.put({keys[f]: data for f, data in result.items()})
    touched = [f for f in files if corrected[f] != before[f]]
    bases = base_texts(worktree, sha, touched)
    fixed: list[str] = []
    dropped: dict[str, list[tuple[int, int]]] = {}
    for f in touched:
        old = _text(before[f])
        new, lost = keep_changed(old, _text(corrected[f]), changed_lines(bases.get(f), old))
        if lost:
            dropped[f] = lost
        if new != old:
            (worktree / f).write_bytes(new.encode("utf-8", "surrogateescape"))
            fixed.append(f)
    return fixed, dropped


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
        out=print, sha: str = "", gate: str = "", left: list[str] | None = None) -> int:
    """Lints [groups] ({module: files}), one detekt per module in parallel; with [fix], autocorrects first. [sha]: the
    merge base; without it (never with [fix]) no finding is marked revived. [gate]: what the last line calls the real
    gate (default: the queued lint). [left] collects the findings: empty beside EXIT_FAILED, detekt itself failed."""
    gate = gate or ("the queued build.sh lint" + (f" --module {next(iter(groups))}" if len(groups) == 1 else "")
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
    cache = Cache(spool / "lint-cache", worktree)
    fixed: list[str] = []
    dropped: dict[str, list[tuple[int, int]]] = {}
    if fix:
        fixed, dropped = autocorrect(java, worktree, groups, jars, finding, sha, out, cache)
    with ThreadPoolExecutor(max_workers=len(groups)) as pool:
        results = list(pool.map(lambda m: report(java, worktree, m, groups[m], jars, finding, cache), groups))
    status = EXIT_OK
    findings: list[str] = []
    for (code, lines, errors, _), m in zip(results, groups):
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
    for f, spans in dropped.items():
        at = ", ".join(str(first) if first == last else f"{first}-{last}" for first, last in spans[:DROPPED_MAX])
        more = f" and {len(spans) - DROPPED_MAX} more" if len(spans) > DROPPED_MAX else ""
        out(f"dropped: {f}: {len(spans)} correction(s) outside the lines changed since {sha[:9]}, at line {at}{more}")
    if left is not None:
        left += findings
    marks = revived(worktree, sha, [finding_parts(ln) for ln in findings]) if sha else [False] * len(findings)
    for ln, old in zip(findings, marks):
        out(ln + (REVIVED_MARK if old else ""))
    if any(marks):
        out(REVIVED_NOTE)
    took = time.monotonic() - start
    files_hit = len({ln.split(":", 1)[0] for ln in findings})
    summary = f"{len(findings)} finding(s) in {files_hit} file(s)" if findings else "no finding"
    if fix:
        lost = sum(len(spans) for spans in dropped.values())
        summary = f"fixed {len(fixed)} file(s); " + (f"dropped {lost} correction(s); " if lost else "") + f"{summary} left"
    known = total - sum(read for _, _, _, read in results)
    if known:
        summary += f"; {known} file(s) unchanged since an earlier lint, not read again"
    out(f"lint --{'fix' if fix else 'local'}: {summary} ({took:.1f} s); {gate}")
    return status
