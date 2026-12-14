#!/usr/bin/env python3
"""TLG-61: move engine/ and game/ into :engine-runtime and :engine-desktop (docs/design/TLG-61.md section 4).

  plan [--json]               place every engine/** and game/** file and resource; exit 1 on drift
  apply [--base REF] [--no-commit]
                              git mv every placed file into its module and commit (pure moves, idempotent)
  check-branches [--onto REF] [BRANCH...]
                              for each agents/* branch: merge conflicts with REF and files added at the old paths
  jar-diff BEFORE AFTER       compare the entry lists of two game jars

Run from the repository root. Pure Python (no Gradle). The rules are the constants below.
"""
import argparse
import json
import os
import re
import subprocess
import sys
import zipfile
from collections import defaultdict
from pathlib import Path

PKG = "com/pafoid/skate"
OLD_KOTLIN = "src/main/kotlin"
OLD_RESOURCES = "src/main/resources"
RUNTIME = "engine-runtime"
DESKTOP = "engine-desktop"
MODULES = (RUNTIME, DESKTOP)
MOVED_DIRS = ("engine/", "game/")

# --- Rules (design section 1). Paths are relative to com/pafoid/skate/. ---

# Every file under these prefixes is desktop-home, except DESKTOP_EXCEPTIONS.
DESKTOP_PREFIXES = (
    "engine/render/rhi/opengl/",
    "engine/render/rhi/vulkan/",
    "engine/input/glfw/",
    "engine/assets/decode/desktop/",
)
DESKTOP_EXCEPTIONS = {
    # Pure-Kotlin GLSL rewriter called by ShaderLoader: runtime, same package
    "engine/render/rhi/vulkan/GlslToVulkan.kt",
}
DESKTOP_FILES = {
    # desktop side of the platform seams
    "engine/platform/memory/LwjglNativeAllocator.kt",
    "engine/core/DesktopPlatformHost.kt",
    "engine/core/GlContextHints.kt",
    "engine/core/Window.kt",
    "engine/core/WindowController.kt",
    "engine/audio/LwjglAudioDevice.kt",
    # desktop-only tools
    "engine/utils/ScreenshotUtils.kt",
    "engine/utils/testing/FrameCapture.kt",
    "engine/utils/testing/VisualAssertion.kt",
    # Steam, GraalJS
    "engine/platform/SteamPlatformServices.kt",
    "engine/platform/SteamPeerNetwork.kt",
    "engine/scripting/host/TypeScriptHost.kt",
    # the desktop game launcher (Main-Class of the desktop game jar)
    "game/GameMain.kt",
    "game/GameBin.kt",
    "game/GameGraphics.kt",
    "game/GameLoop.kt",
    "game/GameStartup.kt",
    "game/GameView.kt",
}
# Runtime files allowed to reference a desktop file until their seam is cut. Empty: the Q1 (a) cuts are done.
PARKED = set()

# Resources (design section 1.1), relative to src/main/resources. First matching prefix wins; unmatched stay.
RESOURCE_RULES = (
    ("META-INF/services/", DESKTOP),
    ("scripting/ts-prelude.js", DESKTOP),
    ("textures/default.png", RUNTIME),
    ("app_icon.png", RUNTIME),
    ("fonts/", RUNTIME),
    ("samples/showcase/", RUNTIME),
)

COMMIT_MESSAGE = "TLG-61: move engine/ and game/ into :engine-runtime / :engine-desktop (pure git mv)"


def kotlin_root(module):
    return f"{module}/src/main/kotlin" if module else OLD_KOTLIN


def resources_root(module):
    return f"{module}/src/main/resources" if module else OLD_RESOURCES


def place_source(rel):
    """Module of a source file, by its path under com/pafoid/skate; None if it stays in the root project."""
    if not rel.startswith(MOVED_DIRS):
        return None
    if rel in DESKTOP_EXCEPTIONS:
        return RUNTIME
    if rel in DESKTOP_FILES or rel.startswith(DESKTOP_PREFIXES):
        return DESKTOP
    return RUNTIME


def place_resource(rel):
    for prefix, module in RESOURCE_RULES:
        if rel == prefix or (prefix.endswith("/") and rel.startswith(prefix)):
            return module
    return None


# --- Scanning ---

def walk(base):
    """Files under base (a Path), as sorted paths relative to it."""
    if not base.is_dir():
        return []
    out = []
    for dp, _, fns in os.walk(base):
        for fn in fns:
            out.append((Path(dp) / fn).relative_to(base).as_posix())
    return sorted(out)


def scan_sources(repo):
    """{rel under com/pafoid/skate: (root, text)} over the three source roots."""
    files = {}
    for module in ("",) + MODULES:
        base = repo / kotlin_root(module) / PKG
        for rel in walk(base):
            if rel.endswith(".kt"):
                files[rel] = (kotlin_root(module), (base / rel).read_text(encoding="utf-8", errors="replace"))
    return files


def scan_resources(repo):
    """{rel under resources: root} over the three resource roots."""
    out = {}
    for module in ("",) + MODULES:
        for rel in walk(repo / resources_root(module)):
            out[rel] = resources_root(module)
    return out


# --- Approximate dependency graph (imports, fully qualified names, same-package names) ---

_STRINGS = re.compile(r'"""[\s\S]*?"""|"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])*\'')
_COMMENTS = re.compile(r'/\*[\s\S]*?\*/|//[^\n]*')
# Top-level (column 0), non-private declarations: the names another file can reference
_DECL = re.compile(
    r'^(?:(?:public|internal|protected|data|sealed|enum|abstract|open|inline|value|annotation|const|'
    r'expect|actual|operator|infix|tailrec|suspend|fun)\s+)*'
    r'(?:class|interface|object|typealias|fun|val|var)\s+(?:<[^>]*>\s*)?(?:[\w.<>?, ]+\.)?`?(\w+)', re.M)
_PACKAGE = re.compile(r'^\s*package\s+([\w.]+)', re.M)
_IMPORT = re.compile(r'^\s*import\s+([\w.]+)(\.\*)?(?:\s+as\s+\w+)?', re.M)
_QUALIFIED = re.compile(r'com\.pafoid\.skate(?:\.\w+)+')
_IDENT = re.compile(r'\b[A-Za-z_]\w*\b')


def strip_code(text):
    return _STRINGS.sub('""', _COMMENTS.sub(" ", text))


def dependencies(texts):
    """{file: set of files it references}, for {file: source text}. An over-approximation; only the compiler is exact."""
    code = {f: strip_code(t) for f, t in texts.items()}
    pkg_of, decls = {}, {}
    by_name = defaultdict(set)
    pkg_files = defaultdict(set)
    for f, c in code.items():
        m = _PACKAGE.search(c)
        pkg_of[f] = m.group(1) if m else ""
        decls[f] = set(_DECL.findall(c)) - {""}
        pkg_files[pkg_of[f]].add(f)
        for n in decls[f]:
            by_name[(pkg_of[f], n)].add(f)

    def resolve(fq):
        # The longest known package wins: com.pafoid.skate.engine.ecs.Foo.Bar is Foo in ...engine.ecs, never a
        # name "engine" declared in com.pafoid.skate
        if fq in pkg_files:
            return set()
        parts = fq.split(".")
        for i in range(len(parts) - 1, 0, -1):
            pkg = ".".join(parts[:i])
            if pkg in pkg_files:
                return by_name.get((pkg, parts[i]), set())
        return set()

    deps = {}
    for f, c in code.items():
        idents = set(_IDENT.findall(c))
        d = set()
        for m in _IMPORT.finditer(c):
            fq, star = m.group(1), m.group(2)
            if not fq.startswith("com.pafoid.skate"):
                continue
            if star:
                d |= {g for g in pkg_files.get(fq, ()) if decls[g] & idents}
            else:
                d |= resolve(fq)
        body = _IMPORT.sub("", _PACKAGE.sub("", c))
        for m in _QUALIFIED.finditer(body):
            d |= resolve(m.group(0))
        d |= {g for g in pkg_files[pkg_of[f]] if decls[g] & idents}
        d.discard(f)
        deps[f] = d
    return deps


# --- plan ---

def plan(repo):
    sources = scan_sources(repo)
    resources = scan_resources(repo)
    deps = dependencies({f: t for f, (_, t) in sources.items()})
    placed = {f: place_source(f) for f in sources}
    moves = []
    for f, (root, _) in sorted(sources.items()):
        module = placed[f]
        if module is not None and root != kotlin_root(module):
            moves.append((f"{root}/{PKG}/{f}", f"{kotlin_root(module)}/{PKG}/{f}"))
    res_placed = {}
    for rel, root in sorted(resources.items()):
        module = place_resource(rel)
        res_placed[rel] = module
        if module is not None and root != resources_root(module):
            moves.append((f"{root}/{rel}", f"{resources_root(module)}/{rel}"))
    drift = []
    for f in sorted(sources):
        module = placed[f]
        if module is None:
            continue
        for g in sorted(deps[f]):
            target = placed[g]
            if target is None:
                drift.append(f"{f} ({module}) -> {g} (root project: editor/templates/Main)")
            elif module == RUNTIME and target == DESKTOP and f not in PARKED:
                drift.append(f"{f} (runtime) -> {g} (desktop)")
    # A rule naming a file that no longer exists is drift too: the rules are stale.
    missing = sorted((DESKTOP_FILES | DESKTOP_EXCEPTIONS | PARKED) - set(sources))
    drift += [f"rule names a missing file: {m}" for m in missing]
    counts = defaultdict(int)
    for f, m in placed.items():
        counts[m or "root"] += 1
    return {
        "counts": dict(counts),
        "desktop": sorted(f for f, m in placed.items() if m == DESKTOP),
        "resources": {k: v for k, v in res_placed.items() if v},
        "moves": moves,
        "drift": drift,
    }


def cmd_plan(repo, as_json):
    p = plan(repo)
    if as_json:
        print(json.dumps(p, indent=1))
    else:
        c = p["counts"]
        print(f"sources: runtime {c.get(RUNTIME, 0)}, desktop {c.get(DESKTOP, 0)}, root project {c.get('root', 0)}")
        print(f"resources to modules: {len(p['resources'])}; moves pending: {len(p['moves'])}")
        print("desktop files:")
        for f in p["desktop"]:
            print(f"  {f}")
        if p["drift"]:
            print(f"DRIFT ({len(p['drift'])}):")
            for d in p["drift"]:
                print(f"  {d}")
        else:
            print("no drift")
    return 1 if p["drift"] else 0


# --- apply ---

def git(repo, *args, check=True):
    r = subprocess.run(["git", *args], cwd=repo, capture_output=True, text=True)
    if check and r.returncode != 0:
        raise SystemExit(f"git {' '.join(args)} failed: {r.stderr.strip()}")
    return r


def cmd_apply(repo, base, commit):
    if git(repo, "status", "--porcelain").stdout.strip():
        print("apply: the working tree is not clean", file=sys.stderr)
        return 2
    if base and git(repo, "merge-base", "--is-ancestor", base, "HEAD", check=False).returncode != 0:
        print(f"apply: {base} is not merged into HEAD; merge it first", file=sys.stderr)
        return 2
    settings = (repo / "settings.gradle").read_text(encoding="utf-8")
    if any(f"':{m}'" not in settings for m in MODULES):
        print("apply: settings.gradle does not include the modules (prep commit P1 missing)", file=sys.stderr)
        return 2
    p = plan(repo)
    if p["drift"]:
        print("apply: drift, run plan", file=sys.stderr)
        return 1
    if not p["moves"]:
        print("apply: nothing to move (already applied)")
        return 0
    for src, dst in p["moves"]:
        (repo / dst).parent.mkdir(parents=True, exist_ok=True)
    # git mv in batches per destination directory (one call per file is slow on large trees)
    by_dir = defaultdict(list)
    for src, dst in p["moves"]:
        if Path(src).name != Path(dst).name:
            raise SystemExit(f"apply: a move renames a file: {src} -> {dst}")
        by_dir[str(Path(dst).parent)].append(src)
    for dst_dir, srcs in sorted(by_dir.items()):
        for i in range(0, len(srcs), 200):
            git(repo, "mv", "-k", *srcs[i:i + 200], dst_dir)
    left = [s for s, _ in p["moves"] if (repo / s).exists()]
    if left:
        raise SystemExit(f"apply: not moved: {left[:5]}")
    # remove the now empty directories under the old roots
    for root in (OLD_KOTLIN + "/" + PKG, OLD_RESOURCES):
        for dp, _, _ in os.walk(repo / root, topdown=False):
            if Path(dp) != repo / root and not os.listdir(dp):
                Path(dp).rmdir()
    print(f"moved {len(p['moves'])} files")
    if commit:
        git(repo, "commit", "-q", "-m", COMMIT_MESSAGE)
        print(git(repo, "log", "--oneline", "-1").stdout.strip())
    return 0


# --- check-branches ---

OLD_PREFIXES = tuple(f"{OLD_KOTLIN}/{PKG}/{d}" for d in MOVED_DIRS)


def cmd_check_branches(repo, onto, branches):
    if not branches:
        refs = git(repo, "for-each-ref", "--format=%(refname:short)", "refs/heads/agents/").stdout.split()
        branches = refs
    status = 0
    for b in branches:
        added = git(repo, "diff", "--name-only", "--diff-filter=A", f"{onto}...{b}").stdout.split()
        stray = [f for f in added if f.startswith(OLD_PREFIXES)]
        r = git(repo, "merge-tree", "--write-tree", "--name-only", "--no-messages", onto, b, check=False)
        conflicts = r.stdout.split("\n")[1:] if r.returncode == 1 else []
        conflicts = [c for c in conflicts if c.strip()]
        ok = not stray and not conflicts and r.returncode in (0, 1)
        print(f"{b}: {'ok' if ok else 'NEEDS WORK'}")
        for f in stray:
            print(f"  added at the old path (git mv it into its module): {f}")
        for c in conflicts:
            print(f"  conflict: {c}")
        if r.returncode not in (0, 1):
            print(f"  merge-tree failed: {r.stderr.strip()}")
        if not ok:
            status = 1
    return status


# --- jar-diff ---

def jar_entries(path):
    with zipfile.ZipFile(path) as z:
        return sorted(z.namelist())


EXPECTED_NEW = {f"META-INF/{RUNTIME}.kotlin_module", f"META-INF/{DESKTOP}.kotlin_module"}


def jar_diff(before, after):
    a, b = set(jar_entries(before)), set(jar_entries(after))
    return sorted(a - b), sorted(b - a)


def cmd_jar_diff(before, after):
    removed, added = jar_diff(before, after)
    for e in removed:
        print(f"- {e}")
    for e in added:
        print(f"+ {e}")
    unexpected = [e for e in removed] + [e for e in added if e not in EXPECTED_NEW]
    print(f"{len(removed)} removed, {len(added)} added, {len(unexpected)} unexpected")
    return 1 if unexpected else 0


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--repo", default=".", help="repository root (default: .)")
    sub = ap.add_subparsers(dest="cmd", required=True)
    p = sub.add_parser("plan")
    p.add_argument("--json", action="store_true")
    a = sub.add_parser("apply")
    a.add_argument("--base", default="master", help="ref that must be merged into HEAD (default: master; '' skips)")
    a.add_argument("--no-commit", action="store_true")
    c = sub.add_parser("check-branches")
    c.add_argument("--onto", default="HEAD")
    c.add_argument("branches", nargs="*")
    j = sub.add_parser("jar-diff")
    j.add_argument("before")
    j.add_argument("after")
    args = ap.parse_args(argv)
    repo = Path(args.repo).resolve()
    if args.cmd == "plan":
        return cmd_plan(repo, args.json)
    if args.cmd == "apply":
        return cmd_apply(repo, args.base, not args.no_commit)
    if args.cmd == "check-branches":
        return cmd_check_branches(repo, args.onto, args.branches)
    return cmd_jar_diff(args.before, args.after)


if __name__ == "__main__":
    sys.exit(main())
