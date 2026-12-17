#!/usr/bin/env python3
"""TLG-90 (TLG-85 S3): move the skate code out of com.pafoid.skate.game into the engine packages.

    skate-move.py plan            print the moves and the files the rewrite would change (nothing is written)
    skate-move.py plan --json     the same as JSON: {"moves": [[old, new], ...], "rewrites": [path, ...]}
    skate-move.py mv              git mv every file of the move (commit 1: pure renames)
    skate-move.py rewrite         package lines, imports, qualified names, paths, detekt baselines (commit 2)
    skate-move.py tests --to MODULE [--dry-run] PATH...
                                  TLG-106: move root test files (or folders of them) into MODULE's tests, packages
                                  unchanged; MODULE is engine-runtime, engine-desktop, guards, or
                                  engine-runtime:fixtures / guards:fixtures (their testFixtures). See cmd_tests.

Every step is idempotent: a second run finds nothing to move and nothing to rewrite. `rewrite` also works on a branch
that merged the move later: it rewrites the old names the branch added.

What moves where (docs/design/TLG-85.md §6):
  game/{player,input,net,skateboard,items}  -> engine/gameplay/skate/<same>
  game/player pure component and system files -> engine/ecs/components, engine/ecs/systems
  game/prefabs catalog, Floor, MaterialType -> engine/assets/prefab; the skate prefabs -> engine/gameplay/skate/prefabs
  their tests (and the stray game/ui test)  -> src/test/.../engine/gameplay/skate/<same>
game/samples stays (S4).

The rewrite:
  - `package` lines of moved files;
  - qualified names `com.pafoid.skate.game.<sub>.<Name>` in every tracked text file (imports, code, KDoc, strings,
    META-INF/services, test-durations.tsv, detekt baselines, living docs), by the new package of <Name>;
  - wildcard imports of a moved package become wildcard imports of the packages its used names went to;
  - files that saw names of their old package without an import (the package was split) get explicit imports;
  - imports of the file's own package are dropped; a ktlint-ordered import block stays ordered;
  - detekt `ImportOrdering` baseline IDs follow the import blocks they describe;
  - repo paths of moved files (`.../com/pafoid/skate/game/<sub>/<File>.kt`), e.g. in guard allowlists;
  - EngineGameBoundaryGuardTest: moved files leave GAME_PACKAGE_ALLOWED (its fixtures keep the old names).
Historical records (docs/design, docs/testing, docs/backlog-archive.md, .issues) and the generated agent files keep
the old names.
"""
import json
import os
import re
import subprocess
import sys

BASE = "com/pafoid/skate/"
MAIN = "engine-runtime/src/main/kotlin/" + BASE
TEST = "src/test/kotlin/" + BASE
# TLG-112: test sources in every module that holds tests (TLG-106 moves the engine's tests out of the root project)
TESTS = tuple(m + TEST for m in ("", "engine-runtime/", "engine-desktop/"))
SUBS = ("player", "input", "net", "skateboard", "items", "prefabs")
ECS_COMPONENTS = {"SkateStateComponent.kt", "SkateTrickInputComponent.kt"}
ECS_SYSTEMS = {"SkateSystems.kt", "SkateSurfaceSystem.kt", "SkateBailCraterSystem.kt"}
ASSET_PREFAB = {"PrefabCatalog.kt", "Floor.kt", "MaterialType.kt"}
GUARD = TEST + "architecture/EngineGameBoundaryGuardTest.kt"
SELF = ("tools/herdr/skate-move.py", "tools/herdr/skate-move.test.sh", "tools/herdr/skate-branch-check.sh")
SKIP_PREFIXES = ("docs/design/", "docs/testing/", "docs/backlog-archive.md", ".issues/", ".github/agents/",
                 ".claude/agents/", ".agents/", ".kiro/", ".opencode/", "graphify-out/")
TEXT_EXT = (".kt", ".kts", ".md", ".tsv", ".xml", ".sh", ".py", ".yml", ".yaml", ".txt", ".properties", ".json",
            ".gradle", ".toml", ".lua", ".ps1")
KOTLIN_EXT = (".kt", ".kts")

OLD_PKG = re.compile(r"com\.pafoid\.skate\.game\.(" + "|".join(SUBS) + r"|ui)\b")
QUALIFIED = re.compile(r"\bcom\.pafoid\.skate\.game\.(" + "|".join(SUBS) + r"|ui)\.(`[^`]+`|[A-Za-z_]\w*|\*)")
SHORT_PATH = re.compile(r"(?<![\w/])game/(" + "|".join(SUBS) + r")/(\w+)\.kt\b")  # in docs: game/input/X.kt
OLD_PATH = re.compile(r"((?:[\w.-]+/)*?)com/pafoid/skate/game/(" + "|".join(SUBS) + r"|ui)/(\w+)\.kt\b")


def git(*args, check=True):
    return subprocess.run(["git", *args], check=check, capture_output=True, text=True).stdout


def tracked():
    return [p for p in git("ls-files", "-z").split("\0") if p]


def target_dir(rel):
    """New repo path of an old `game/<sub>/<File>.kt` main or test path, or None when it does not move."""
    for root, is_main in ((MAIN, True), *((t, False) for t in TESTS)):
        if not rel.startswith(root + "game/"):
            continue
        parts = rel[len(root + "game/"):].split("/")
        if len(parts) != 2:
            return None
        sub, name = parts
        if is_main:
            if sub not in SUBS:
                return None
            if sub == "player" and name in ECS_COMPONENTS:
                return root + "engine/ecs/components/" + name
            if sub == "player" and name in ECS_SYSTEMS:
                return root + "engine/ecs/systems/" + name
            if sub == "prefabs" and name in ASSET_PREFAB:
                return root + "engine/assets/prefab/" + name
            return root + "engine/gameplay/skate/" + sub + "/" + name
        if sub in SUBS:
            return root + "engine/gameplay/skate/" + sub + "/" + name
        if sub == "ui" and name == "PauseMenuParityTest.kt":
            return root + "engine/gameplay/skate/" + name
        return None
    return None


def package_of_path(rel):
    for root in (MAIN, *TESTS):
        if rel.startswith(root):
            return "com.pafoid.skate." + os.path.dirname(rel[len(root):]).replace("/", ".")
    return None


class Move:
    def __init__(self, old, new):
        self.old, self.new = old, new
        self.old_pkg, self.new_pkg = package_of_path(old), package_of_path(new)
        self.sub = self.old_pkg.rsplit(".", 1)[1]

    def current(self, files):
        return self.new if self.new in files else self.old


def planned_moves(files):
    """Moves from the tracked files: old paths still present, or new paths already moved (idempotent re-runs)."""
    moves, seen = [], set()
    for rel in sorted(files):
        new = target_dir(rel)
        if new:
            moves.append(Move(rel, new))
            seen.add(new)
    for rel in sorted(files):
        if rel in seen:
            continue
        for root in (MAIN, *TESTS):
            for old_sub in SUBS + ("ui",):
                old = root + "game/" + old_sub + "/" + os.path.basename(rel)
                if rel not in seen and target_dir(old) == rel:
                    moves.append(Move(old, rel))
                    seen.add(rel)
    uniq = {m.old: m for m in moves}
    return sorted(uniq.values(), key=lambda m: m.old)


# --- Kotlin lexing -----------------------------------------------------------------------------------------------

def code_only(text):
    """[text] with comments and string contents blanked (string templates stay code); same length and lines."""
    out = list(text)
    n = len(text)
    stack = []  # ["str", '"' or '\"\"\"'] or ["tpl", brace depth]

    def blank(a, b):
        for k in range(a, min(b, n)):
            if out[k] != "\n":
                out[k] = " "

    i = 0
    while i < n:
        c = text[i]
        if stack and stack[-1][0] == "str":
            delim = stack[-1][1]
            if delim == '"' and c == "\\":
                blank(i, i + 2)
                i += 2
            elif text.startswith(delim, i):
                j = i + len(delim)
                while delim == '"""' and j < n and text[j] == '"':
                    j += 1
                blank(i, j - len(delim))
                stack.pop()
                i = j
            elif text.startswith("${", i):
                stack.append(["tpl", 0])
                blank(i, i + 2)
                i += 2
            elif c == "$" and i + 1 < n and (text[i + 1].isalpha() or text[i + 1] == "_"):
                out[i] = " "
                i += 1
                while i < n and (text[i].isalnum() or text[i] == "_"):
                    i += 1
            else:
                blank(i, i + 1)
                i += 1
            continue
        if text.startswith("//", i):
            j = text.find("\n", i)
            j = n if j < 0 else j
            blank(i, j)
            i = j
        elif text.startswith("/*", i):
            j, lvl = i + 2, 1
            while j < n and lvl:
                if text.startswith("/*", j):
                    lvl, j = lvl + 1, j + 2
                elif text.startswith("*/", j):
                    lvl, j = lvl - 1, j + 2
                else:
                    j += 1
            blank(i, j)
            i = j
        elif text.startswith('"""', i):
            stack.append(["str", '"""'])
            i += 3
        elif c == '"':
            stack.append(["str", '"'])
            i += 1
        elif c == "'":
            j = i + 1
            while j < n and text[j] != "'" and text[j] != "\n":
                j += 2 if text[j] == "\\" else 1
            blank(i + 1, j)
            i = j + 1
        else:
            if stack and c == "{":
                stack[-1][1] += 1
            elif stack and c == "}":
                if stack[-1][1] == 0:
                    stack.pop()
                    blank(i, i + 1)
                else:
                    stack[-1][1] -= 1
            i += 1
    return "".join(out)


TOP_DECL = re.compile(
    r"^(?:@[\w.]+(?:\([^)]*\))?\s+)*((?:(?:public|internal|private|protected|data|sealed|abstract|open|enum|value|"
    r"inline|annotation|const|lateinit|operator|infix|tailrec|suspend|external|fun(?=\s+interface))\s+)*)"
    r"(class|interface|object|typealias|fun|val|var)\b(.*)$")


def top_level_names(text):
    """Non-private top-level declaration names of a Kotlin source (column 0 declarations)."""
    names = set()
    for line in code_only(text).splitlines():
        m = TOP_DECL.match(line)
        if not m or "private" in m.group(1).split():
            continue
        kind, rest = m.group(2), m.group(3)
        if kind in ("class", "interface", "object", "typealias"):
            n = re.match(r"\s+(`[^`]+`|\w+)", rest)
        else:
            rest = re.sub(r"^\s*<(?:[^<>]|<[^<>]*>)*>", "", rest)  # type parameters
            head = re.split(r"[(:=]", rest, maxsplit=1)[0] if kind != "fun" else rest.split("(", 1)[0]
            n = re.search(r"(`[^`]+`|\w+)\s*$", head)
        if n:
            names.add(n.group(1))
    return names


IMPORT = re.compile(r"^import\s+([\w.`*]+)(?:\s+as\s+(\w+))?\s*;?\s*$")
PACKAGE = re.compile(r"^package\s+([\w.]+)", re.M)


def import_block(lines):
    """(first, last) line indexes of the import lines, or None."""
    idx = [i for i, l in enumerate(lines) if l.startswith("import ")]
    return (idx[0], idx[-1]) if idx else None


def ktlint_key(imp):
    path, alias = imp
    group = 1 if path.startswith("java.") else 2 if path.startswith("javax.") else 3 if path.startswith("kotlin.") else 0
    if alias:
        group = 4
    return (group, path.replace("`", ""))


def is_ordered(imports):
    keys = [ktlint_key(i) for i in imports]
    return keys == sorted(keys)


class Table:
    """(old package, name) -> new package, from every moved file."""

    def __init__(self, moves, files, read):
        self.by_name, self.errors = {}, []
        self.test_only = set()  # (old package, name) declared by test sources: main sources cannot import them
        self.pkgs = {}  # old package -> set of new packages
        for m in moves:
            text = read(m.current(files))
            for name in top_level_names(text):
                key = (m.old_pkg, name)
                if m.old.startswith(TESTS):
                    self.test_only.add(key)
                prev = self.by_name.get(key)
                if prev and prev != m.new_pkg:
                    self.errors.append(f"{m.old_pkg}.{name} is declared twice, moving to {prev} and {m.new_pkg}")
                self.by_name[key] = m.new_pkg
            self.pkgs.setdefault(m.old_pkg, set()).add(m.new_pkg)

    def new_pkg(self, old_pkg, name):
        return self.by_name.get((old_pkg, name))

    def names_of(self, old_pkg, main=False):
        return {n: p for (o, n), p in self.by_name.items() if o == old_pkg and not (main and (o, n) in self.test_only)}


def rewrite_qualified(text, table, warnings, path):
    def sub(m):
        old_pkg = "com.pafoid.skate.game." + m.group(1)
        name = m.group(2)
        if name == "*":
            return m.group(0)
        new = table.new_pkg(old_pkg, name)
        if not new:
            if m.group(1) != "ui":
                warnings.append(f"{path}: unknown name {old_pkg}.{name}")
            return m.group(0)
        return new + "." + name
    return QUALIFIED.sub(sub, text)


def rewrite_paths(text, tail_map, short=False):
    def sub(m):
        new = tail_map.get(f"com/pafoid/skate/game/{m.group(2)}/{m.group(3)}.kt")
        return m.group(1) + new if new else m.group(0)

    def sub_short(m):
        new = tail_map.get(f"com/pafoid/skate/game/{m.group(1)}/{m.group(2)}.kt")
        return new[len(BASE):] if new else m.group(0)
    text = OLD_PATH.sub(sub, text)
    return SHORT_PATH.sub(sub_short, text) if short else text


def parse_imports(lines):
    block = import_block(lines)
    imports = []
    if block:
        for l in lines[block[0]:block[1] + 1]:
            m = IMPORT.match(l.rstrip("\r"))
            if m:
                imports.append((m.group(1), m.group(2)))
    return block, imports


def fix_kotlin(text, original, old_pkg_of_file, table, warnings, path):
    """Imports of a Kotlin file after its qualified names were rewritten ([original]: the file before the rewrite).
    [old_pkg_of_file]: its package before the move when it moved (it saw that package's names without imports).
    Returns the new text and the original and new import lists."""
    lines = text.split("\n")
    pm = PACKAGE.search(text)
    own = pm.group(1) if pm else ""
    block, imports = parse_imports(lines)
    _, orig_imports = parse_imports(original.split("\n"))
    if block and len(imports) != block[1] - block[0] + 1 - sum(
            1 for l in lines[block[0]:block[1] + 1] if not l.strip()):
        warnings.append(f"{path}: import block holds other lines; imports left as they are")
        return text, None
    cr = "\r" if block and lines[block[0]].endswith("\r") else ""
    main = "/src/test" not in "/" + path
    # Names the code uses: the file without its package and import lines.
    body = "\n".join(l for l in lines if not l.startswith("import ") and not l.startswith("package "))
    used = set(re.findall(r"`[^`]+`|[A-Za-z_]\w*", code_only(body)))

    new_imports = []
    for p, alias in imports:
        m = re.match(r"com\.pafoid\.skate\.game\.(\w+)\.\*$", p)
        if m and ("com.pafoid.skate.game." + m.group(1)) in table.pkgs:
            names = table.names_of("com.pafoid.skate.game." + m.group(1), main)
            for pkg in sorted({q for n, q in names.items() if n in used}):
                new_imports.append((pkg + ".*", None))
            continue
        new_imports.append((p, alias))
    if old_pkg_of_file:
        imported = {a or p.rsplit(".", 1)[1] for p, a in new_imports}
        for name, pkg in sorted(table.names_of(old_pkg_of_file, main).items()):
            if pkg == own or name not in used:
                continue
            if name in imported:
                if (pkg + "." + name, None) not in new_imports:
                    warnings.append(f"{path}: {name} is imported from elsewhere; {pkg}.{name} not imported")
                continue
            new_imports.append((pkg + "." + name, None))
    seen, result = set(), []
    for p, a in new_imports:
        if a is None and not p.endswith(".*") and p.rsplit(".", 1)[0] == own:
            continue  # own package
        if p == own + ".*" or (p, a) in seen:
            continue
        seen.add((p, a))
        result.append((p, a))
    if is_ordered(orig_imports):
        result.sort(key=ktlint_key)
    if result == imports:
        return text, (orig_imports, result)
    rendered = [f"import {p}" + (f" as {a}" if a else "") + cr for p, a in result]
    if block:
        lines[block[0]:block[1] + 1] = rendered
        if not rendered and 0 < block[0] < len(lines) and not lines[block[0]].strip() and not lines[block[0] - 1].strip():
            del lines[block[0]]
    elif rendered:
        at = next((i for i, l in enumerate(lines) if l.startswith("package ")), -1)
        eol = "\r" if at >= 0 and lines[at].endswith("\r") else ""
        lines[at + 1:at + 1] = [eol] + [r + eol for r in rendered]
    return "\n".join(lines), (orig_imports, result)


def read_file(path):
    with open(path, encoding="utf-8", newline="") as f:
        return f.read()


def write_file(path, text):
    with open(path, "w", encoding="utf-8", newline="") as f:
        f.write(text)


def baseline_of(path):
    """The detekt baseline of the module holding [path]."""
    d = os.path.dirname(path)
    while d:
        if os.path.isfile(os.path.join(d, "detekt-baseline.xml")):
            return os.path.join(d, "detekt-baseline.xml")
        d = os.path.dirname(d)
    return "detekt-baseline.xml"


def ordering_id(path, imports):
    return "ImportOrdering:" + os.path.basename(path) + "$" + " ".join(
        "import " + p + (" as " + a if a else "") for p, a in imports)


def is_candidate(path):
    if path in SELF or path.startswith(SKIP_PREFIXES):
        return False
    return path.endswith(TEXT_EXT) or "/META-INF/services/" in path


def collisions(moves, files, table):
    """Moved names that a file staying in their new package already declares."""
    moved_paths = {m.old for m in moves} | {m.new for m in moves}
    by_pkg = {}
    for (old_pkg, name), new_pkg in table.by_name.items():
        by_pkg.setdefault(new_pkg, set()).add(name)
    errors = []
    dirs = {p.replace(".", "/") for p in by_pkg}
    for path in files:
        if not path.endswith(".kt") or path in moved_paths or "/kotlin/" not in path:
            continue
        rel = path.split("/kotlin/", 1)[-1]
        if os.path.dirname(rel) not in dirs:
            continue
        pkg = os.path.dirname(rel).replace("/", ".")
        if pkg in by_pkg:
            clash = top_level_names(read_file(path)) & by_pkg[pkg]
            for name in sorted(clash):
                errors.append(f"{pkg}.{name} is declared by {path} and by a moved file")
    return errors


GAME_IN_CODE = re.compile(r"\bcom\.pafoid\.skate\.game\b(?!\w)")


def guard_allowlists(text, moves, fileset, changed):
    """EngineGameBoundaryGuardTest: moved files leave GAME_PACKAGE_ALLOWED; moved engine files that still use the
    `game` package (game.samples until S4) join ENGINE_TO_GAME_ALLOWED. Its test fixtures keep the old names."""
    olds = {m.old for m in moves}
    lines = [l for l in text.splitlines(True) if l.strip().rstrip(",").strip('"') not in olds]
    still = sorted(m.new for m in moves if m.new.startswith(MAIN + "engine/") and GAME_IN_CODE.search(
        code_only(changed.get(m.current(fileset)) or read_file(m.current(fileset)))))
    start = next((i for i, l in enumerate(lines) if "val ENGINE_TO_GAME_ALLOWED" in l), None)
    if start is None or not lines[start].rstrip().endswith("setOf("):
        return "".join(lines)  # gone, or `emptySet()` once the move merged
    end = next(i for i in range(start, len(lines)) if lines[i].strip() == ")")
    entries = {l.strip().rstrip(",").strip('"') for l in lines[start + 1:end]}
    eol = "\r\n" if lines[start].endswith("\r\n") else "\n"
    indent = re.match(r"\s*", lines[start + 1] if end > start + 1 else lines[start]).group(0)
    entries |= set(still)
    lines[start + 1:end] = [f'{indent}"{e}",{eol}' for e in sorted(entries)]
    return "".join(lines)


def compute(files):
    """(moves, {path: new text}, warnings, errors) of the rewrite on the current tree; nothing is written."""
    moves = planned_moves(files)
    errors, warnings = [], []
    if not moves:
        return moves, {}, warnings, errors
    fileset = set(files)
    table = Table(moves, fileset, read_file)
    errors += table.errors + collisions(moves, files, table)
    tail_map = {}
    for m in moves:
        old_tail, new_tail = m.old.split("/kotlin/", 1)[1], m.new.split("/kotlin/", 1)[1]
        if tail_map.get(old_tail, new_tail) != new_tail:
            errors.append(f"{old_tail} moves to two places")
        tail_map[old_tail] = new_tail
    moved_by_current = {m.current(fileset): m for m in moves}

    hits = set(git("grep", "-lzE", r"com\.pafoid\.skate\.game\.|com/pafoid/skate/game/|game/(" + "|".join(SUBS) + ")/",
                   check=False).split("\0"))
    changed, ordering = {}, {}
    for path in files:
        if path not in hits and path not in moved_by_current:
            continue
        if not is_candidate(path) or path.endswith("detekt-baseline.xml"):
            continue
        m = moved_by_current.get(path)
        original = read_file(path)
        text = original
        if path == GUARD:
            continue  # after the others: its allowlists follow their results
        else:
            if m:
                text = re.sub(r"^package\s+" + re.escape(m.old_pkg) + r"\s*$", "package " + m.new_pkg, text,
                              count=1, flags=re.M)
            text = rewrite_qualified(text, table, warnings, path)
            text = rewrite_paths(text, tail_map, short=path.endswith(".md"))
            if path.endswith(KOTLIN_EXT):
                text, imports = fix_kotlin(text, original, m.old_pkg if m else None, table, warnings, path)
                if imports and imports[0] != imports[1]:
                    ordering.setdefault(baseline_of(m.old if m else path), []).append(
                        (ordering_id(path, imports[0]), ordering_id(path, imports[1])))
        if text != original:
            changed[path] = text
    if GUARD in fileset:
        original = read_file(GUARD)
        text = guard_allowlists(original, moves, fileset, changed)
        if text != original:
            changed[GUARD] = text
    for path in files:
        if not path.endswith("detekt-baseline.xml") or (path not in hits and path not in ordering):
            continue
        original = read_file(path)
        text = original
        for old_id, new_id in ordering.get(path, []):
            text = text.replace(">" + old_id + "<", ">" + new_id + "<")
        for m in moves:  # file-level IDs name the file as <package>.<File>.kt
            name = os.path.basename(m.old)
            text = text.replace("$" + m.old_pkg + "." + name + "<", "$" + m.new_pkg + "." + name + "<")
        text = rewrite_qualified(text, table, warnings, path)
        if text != original:
            changed[path] = text
    return moves, changed, warnings, errors


def cmd_plan(as_json):
    files = tracked()
    moves, changed, warnings, errors = compute(files)
    pending = [m for m in moves if m.old in set(files)]
    if as_json:
        print(json.dumps({"moves": [[m.old, m.new] for m in pending], "rewrites": sorted(changed),
                          "warnings": warnings, "errors": errors}, indent=1))
        return 1 if errors else 0
    for m in pending:
        print(f"MOVE {m.old} -> {m.new}")
    for p in sorted(changed):
        print(f"EDIT {p}")
    for w in warnings:
        print(f"WARN {w}")
    for e in errors:
        print(f"ERROR {e}")
    print(f"{len(pending)} moves, {len(changed)} edits, {len(warnings)} warnings, {len(errors)} errors")
    return 1 if errors else 0


def cmd_mv():
    files = set(tracked())
    moves = [m for m in planned_moves(files) if m.old in files and m.new not in files]
    for m in moves:
        os.makedirs(os.path.dirname(m.new), exist_ok=True)
        git("mv", m.old, m.new)
    for m in moves:
        d = os.path.dirname(m.old)
        if os.path.isdir(d) and not os.listdir(d):
            os.rmdir(d)
    print(f"{len(moves)} files moved")
    return 0


def cmd_rewrite():
    files = tracked()
    moves, changed, warnings, errors = compute(files)
    for e in errors:
        print(f"ERROR {e}")
    if errors:
        return 1
    if any(m.old in set(files) for m in moves):
        print("ERROR run `mv` first: files still at their old paths")
        return 1
    for p, text in sorted(changed.items()):
        write_file(p, text)
    for w in warnings:
        print(f"WARN {w}")
    print(f"{len(changed)} files rewritten")
    return 0


# --- TLG-106: root tests into the engine modules ------------------------------------------------------------------

ROOT_ENGINE_TESTS = "src/test/resources/architecture/root-engine-tests.txt"
TEST_TARGETS = {
    "engine-runtime": "engine-runtime/src/test/kotlin/" + BASE,
    "engine-desktop": "engine-desktop/src/test/kotlin/" + BASE,
    "engine-runtime:fixtures": "engine-runtime/src/testFixtures/kotlin/" + BASE,
    # TLG-114: the source-only architecture guards and the source helpers they share with root's tests
    "guards": "guards/src/test/kotlin/" + BASE,
    "guards:fixtures": "guards/src/testFixtures/kotlin/" + BASE,
}
BASELINE_ID = re.compile(r"^(\s*)<ID>[^:<]+:([^$<]+\.kts?)\$.*</ID>\s*$")


def test_sources(paths, files):
    """Root test .kt files named by [paths] (files or folders; repo paths, or paths relative to com/pafoid/skate/)."""
    found, errors = [], []
    for p in paths:
        p = p.rstrip("/")
        if not p.startswith(TEST):
            p = TEST + p
        hits = [f for f in files if f.endswith(".kt") and (f == p or f.startswith(p + "/"))]
        if not hits:
            errors.append(f"no root test file at {p}")
        found += hits
    return sorted(set(found)), errors


def move_baseline_ids(moved, staying, target):
    """Detekt baseline IDs of the moved files (`Rule:File.kt$...`), from the root baseline to [target]'s.
    An ID names only the file name: when a staying root file has the same name, the ID is copied, not moved.
    Returns ({path: new text}, warnings)."""
    names = {os.path.basename(m) for m in moved}
    shared = names & {os.path.basename(f) for f in staying}
    root_lines = read_file("detekt-baseline.xml").splitlines(True)
    keep, taken = [], []
    for line in root_lines:
        m = BASELINE_ID.match(line)
        if m and m.group(2) in names:
            taken.append(line.strip())
            if m.group(2) not in shared:
                continue
        keep.append(line)
    warnings = [f"{n}: a root file has the same name; its baseline IDs are copied, not moved" for n in sorted(shared)]
    if not taken:
        return {}, warnings
    tpath = target.split("/src/", 1)[0] + "/detekt-baseline.xml"
    tlines = read_file(tpath).splitlines(True) if os.path.isfile(tpath) else \
        ['<?xml version="1.0" ?>\n', "<SmellBaseline>\n", "  <ManuallySuppressedIssues/>\n", "  <CurrentIssues>\n",
         "  </CurrentIssues>\n", "</SmellBaseline>\n"]
    eol = "\r\n" if tlines and tlines[0].endswith("\r\n") else "\n"
    have = {l.strip() for l in tlines}
    end = next(i for i, l in enumerate(tlines) if "</CurrentIssues>" in l)
    for entry in taken:
        if entry in have:
            continue
        at = next((i for i in range(end) if BASELINE_ID.match(tlines[i]) and tlines[i].strip() > entry), end)
        tlines.insert(at, "    " + entry + eol)
        end += 1
        have.add(entry)
    return {"detekt-baseline.xml": "".join(keep), tpath: "".join(tlines)}, warnings


def cmd_tests(argv):
    """`tests --to MODULE [--dry-run] PATH...`: git mv the root test files to MODULE (packages unchanged), delete
    their lines from root-engine-tests.txt (ModuleLayoutGuardTest's list of the engine tests still in root) and move
    their detekt baseline IDs to MODULE's baseline. Idempotent: files already moved are not named again."""
    dry = "--dry-run" in argv
    args = [a for a in argv if a != "--dry-run"]
    if len(args) < 3 or args[0] != "--to" or args[1] not in TEST_TARGETS:
        print("usage: skate-move.py tests --to " + "|".join(TEST_TARGETS) + " [--dry-run] PATH...")
        return 2
    target = TEST_TARGETS[args[1]]
    files = tracked()
    moved, errors = test_sources(args[2:], files)
    for e in errors:
        print(f"ERROR {e}")
    clash = [m for m in moved if target + m[len(TEST):] in set(files)]
    for c in clash:
        print(f"ERROR {target + c[len(TEST):]} exists already")
    if errors or clash:
        return 1
    staying = [f for f in files if f.endswith((".kt", ".kts")) and f not in moved]
    changed, warnings = move_baseline_ids(moved, staying, target)
    rels = {m[len(TEST):] for m in moved}
    if os.path.isfile(ROOT_ENGINE_TESTS):
        listed = read_file(ROOT_ENGINE_TESTS).splitlines(True)
        kept = [l for l in listed if l.strip() not in rels]
        if kept != listed:
            changed[ROOT_ENGINE_TESTS] = "".join(kept)
    for m in moved:
        print(f"MOVE {m} -> {target + m[len(TEST):]}")
    for p in sorted(changed):
        print(f"EDIT {p}")
    for w in warnings:
        print(f"WARN {w}")
    if dry:
        return 0
    for m in moved:
        new = target + m[len(TEST):]
        os.makedirs(os.path.dirname(new), exist_ok=True)
        git("mv", m, new)
        d = os.path.dirname(m)
        while d and os.path.isdir(d) and not os.listdir(d):
            os.rmdir(d)
            d = os.path.dirname(d)
    for p, text in changed.items():
        write_file(p, text)
    print(f"{len(moved)} files moved, {len(changed)} files edited")
    return 0


def main(argv):
    if len(argv) < 2 or argv[1] not in ("plan", "mv", "rewrite", "tests"):
        print(__doc__)
        return 2
    root = git("rev-parse", "--show-toplevel").strip()
    os.chdir(root)
    if argv[1] == "tests":
        return cmd_tests(argv[2:])
    if argv[1] == "plan":
        return cmd_plan("--json" in argv)
    return cmd_mv() if argv[1] == "mv" else cmd_rewrite()


if __name__ == "__main__":
    sys.exit(main(sys.argv))
