#!/usr/bin/env python3
"""Name-based cross-reference dead-code scan for the Skate repo (QA-50).

A non-private, non-override declaration (class, interface, object, fun, top-level/const val, typealias) is
- DEAD when its name occurs nowhere in main code, tests or text resources besides its own declaration;
- TEST-ONLY when main code never uses it but tests do;
- CHAIN when its only uses sit inside DEAD declarations (iterated to a fixpoint).
Name matching is conservative: a name shared with any other symbol counts as a use, so common names are never flagged.
Usage: python3 -I tools/scripts/cleanup_report_names.py <repo-root> <out.tsv>
"""
import os, re, sys
from collections import Counter, defaultdict

ROOT, OUT = sys.argv[1], sys.argv[2]
MAIN_ROOTS = ["src/main/kotlin", "engine-runtime/src/main/kotlin", "engine-desktop/src/main/kotlin",
              "tools/cli/src/main/kotlin", "tools/mcp/src/main/kotlin", "android/src/main/kotlin"]
TEST_ROOTS = ["src/test/kotlin", "src/test-quarantine/kotlin", "tools/cli/src/test/kotlin", "tools/mcp/src/test/kotlin",
              "android/src/test/kotlin", "android/src/androidTest/kotlin"]
# Text that can name a symbol by reflection or script: resources, scripts, build files, manifests, shaders.
RES_EXT = {".kts", ".json", ".xml", ".yml", ".yaml", ".properties", ".scene", ".prefab", ".skproj", ".txt", ".glsl",
           ".vert", ".frag", ".comp", ".gradle", ".toml", ".pro", ".cfg", ".mat", ".py", ".ps1", ".sh"}
SKIP_DIRS = {"build", ".git", "graphify-out", ".gradle", ".idea", "node_modules", ".issues", "docs", "out"}
IDENT = re.compile(r"[A-Za-z_][A-Za-z0-9_]*")
DECL = re.compile(r"^(\s*)((?:@[\w.]+(?:\([^)]*\))?\s+)*)((?:(?:public|internal|protected|private|open|abstract|final|"
                  r"data|sealed|enum|inline|value|annotation|override|suspend|operator|infix|const|lateinit|tailrec|"
                  r"external|actual|expect|inner|fun interface|companion)\s+)*)"
                  r"(class|interface|object|fun|val|var|typealias)\s+(?:<[^>]*>\s*)?(?:[\w.<>?, ]+\.)?`?([A-Za-z_]\w*)`?")
KEEP_NAMES = {"main", "invoke", "get", "set", "plus", "minus", "times", "div", "rem", "contains", "iterator", "next",
              "hasNext", "compareTo", "equals", "hashCode", "toString", "getValue", "setValue", "provideDelegate",
              "unaryMinus", "unaryPlus", "not", "inc", "dec", "rangeTo", "close", "run", "Companion", "values",
              "valueOf", "serializer", "describe"}
KEEP_ANNOT = ("@Test", "@JvmStatic", "@JvmField", "@JvmName", "@Serializable", "@SerialName", "@BeforeEach",
              "@AfterEach", "@ParameterizedTest", "@Keep", "@JsonProperty", "@Expose")


def walk(roots, exts):
    for r in roots:
        base = os.path.join(ROOT, r)
        for d, dirs, files in os.walk(base):
            dirs[:] = [x for x in dirs if x not in SKIP_DIRS]
            for f in files:
                if os.path.splitext(f)[1] in exts:
                    yield os.path.relpath(os.path.join(d, f), ROOT)


def resource_files():
    for d, dirs, files in os.walk(ROOT):
        rel = os.path.relpath(d, ROOT)
        dirs[:] = [x for x in dirs if x not in SKIP_DIRS and not (rel == "." and x in ("assets",) and False)]
        for f in files:
            if os.path.splitext(f)[1] in RES_EXT or "META-INF" in d:
                p = os.path.relpath(os.path.join(d, f), ROOT)
                if os.path.getsize(os.path.join(ROOT, p)) < 4_000_000:
                    yield p


def strip_comments(text):
    # Drop // and /* */ comments so a name in KDoc is not a use; keep strings (reflection, script names).
    text = re.sub(r"/\*.*?\*/", lambda m: "\n" * m.group(0).count("\n"), text, flags=re.S)
    return re.sub(r"(?m)(^|[^:\"])//.*$", r"\1", text)


main_files = sorted(set(walk(MAIN_ROOTS, {".kt"})))
test_files = sorted(set(walk(TEST_ROOTS, {".kt"})))
res_files = sorted(set(resource_files()) - set(main_files) - set(test_files))
src = {}
for p in main_files + test_files + res_files:
    with open(os.path.join(ROOT, p), encoding="utf-8", errors="replace") as fh:
        t = fh.read()
    src[p] = strip_comments(t) if p.endswith((".kt", ".kts")) else t
lines_of = {p: src[p].split("\n") for p in main_files}

# Identifier occurrences per (file, line).
occ = defaultdict(list)  # name -> list of (file, lineno)
for p, t in src.items():
    for i, line in enumerate(t.split("\n"), 1):
        for m in IDENT.finditer(line):
            occ[m.group(0)].append((p, i))


def span_end(lines, start):
    """Last line (1-based) of the declaration that starts at line `start`."""
    depth, seen_brace, paren = 0, False, 0
    indent = len(lines[start - 1]) - len(lines[start - 1].lstrip())
    i = start - 1
    while i < len(lines):
        s = re.sub(r'"(?:\\.|[^"\\])*"', '""', lines[i])
        s = re.sub(r"'(?:\\.|[^'\\])'", "''", s)
        for ch in s:
            if ch == "{":
                depth += 1; seen_brace = True
            elif ch == "}":
                depth -= 1
            elif ch == "(":
                paren += 1
            elif ch == ")":
                paren -= 1
        if seen_brace and depth <= 0 and paren <= 0:
            return i + 1
        if not seen_brace and paren <= 0 and i + 1 < len(lines):
            nxt = lines[i + 1]
            ni = len(nxt) - len(nxt.lstrip())
            stripped = nxt.strip()
            cont = stripped.startswith((".", "?.", "?:", "&&", "||", "+", "-", "*", "/", "=", ":", "{", ")", "->"))
            ends_open = s.rstrip().endswith(("=", "(", ",", "->", "&&", "||", "+", "-", "*", "?:", ":", "{"))
            if stripped and ni <= indent and not cont and not ends_open:
                return i + 1
            if not stripped and depth <= 0 and not ends_open:
                return i + 1
        if not seen_brace and paren <= 0 and i + 1 >= len(lines):
            return i + 1
        i += 1
    return len(lines)


decls = []
for p in main_files:
    lines = lines_of[p]
    class_depth_stack = []
    for i, line in enumerate(lines, 1):
        m = DECL.match(line)
        if not m:
            continue
        indent, annots, mods, kind, name = m.group(1), m.group(2) or "", m.group(3) or "", m.group(4), m.group(5)
        prev = lines[i - 2] if i > 1 else ""
        annot_ctx = annots + prev
        if "private" in mods or "override" in mods or name in KEEP_NAMES or name == "_":
            continue
        if any(a in annot_ctx for a in KEEP_ANNOT):
            continue
        if kind in ("val", "var") and indent and "const" not in mods:
            continue  # member properties: serialized fields and constructor params, too noisy by name
        if kind in ("val", "var") and ("(" in line.split(kind)[0]):
            continue
        end = span_end(lines, i)
        decls.append(dict(file=p, line=i, end=end, kind=kind, name=name, top=not indent))

# Iterate: subtract uses that lie inside dead spans.
dead_spans = defaultdict(list)  # file -> [(start, end)]
status = {}


def in_dead(f, ln):
    return any(a <= ln <= b for a, b in dead_spans.get(f, ()))


for rnd in range(1, 6):
    changed = False
    for idx, d in enumerate(decls):
        if idx in status:
            continue
        uses = [(f, ln) for f, ln in occ[d["name"]] if not (f == d["file"] and ln == d["line"])]
        uses = [(f, ln) for f, ln in uses if not (f == d["file"] and d["line"] <= ln <= d["end"] and d["kind"] != "fun")
                or (f == d["file"] and d["kind"] == "fun" and False)]
        # A recursive fun's own body does not keep it alive.
        uses = [(f, ln) for f, ln in uses if not (f == d["file"] and d["line"] < ln <= d["end"])]
        live = [(f, ln) for f, ln in uses if not in_dead(f, ln)]
        main_live = [u for u in live if u[0] not in test_files]
        if not live:
            status[idx] = "DEAD" if rnd == 1 and not uses else "CHAIN"
            dead_spans[d["file"]].append((d["line"], d["end"]))
            changed = True
        elif not main_live and rnd == 1:
            status[idx] = "TEST-ONLY"
    if not changed:
        break

# Drop findings nested inside another finding of the same file (report the outer one).
found = [(i, d) for i, d in enumerate(decls) if i in status]
out = []
for i, d in found:
    outer = any(j != i and e["file"] == d["file"] and e["line"] < d["line"] and d["end"] <= e["end"]
                and status[j] == status[i] for j, e in found)
    if not outer:
        out.append((status[i], d))
with open(OUT, "w") as fh:
    for st, d in sorted(out, key=lambda x: -(x[1]["end"] - x[1]["line"] + 1)):
        n = d["end"] - d["line"] + 1
        uses = len([u for u in occ[d["name"]] if u[0] in test_files])
        fh.write(f"{st}\t{n}\t{d['file']}:{d['line']}\t{d['kind']}\t{d['name']}\t{'top' if d['top'] else 'member'}\t{uses}\n")
print(len(main_files), len(test_files), len(res_files), len(decls), Counter(s for s, _ in out))
