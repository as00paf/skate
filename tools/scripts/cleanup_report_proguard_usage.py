#!/usr/bin/env python3
"""Turn ProGuard -printusage output into source-level dead-code candidates (QA-50).
Usage: python3 -I tools/scripts/cleanup_report_proguard_usage.py <usage.txt> <repo-root> <out.tsv>
Rows: kind(class|method) lines file:line name scriptHit
Drops compiler-generated members (synthetic, componentN, copy, $default, accessors, lambdas, serializers, WhenMappings)."""
import os, re, sys
from collections import defaultdict

usage, ROOT, OUT = sys.argv[1:4]
ROOTS = ["src/main/kotlin", "engine-runtime/src/main/kotlin", "engine-desktop/src/main/kotlin",
         "tools/cli/src/main/kotlin", "tools/mcp/src/main/kotlin"]
# Source index: package dir -> files; simple name -> declaring file:line
decl_at = {}
DECL = re.compile(r"^\s*(?:[\w@()\" ]+\s)?(?:class|object|interface|enum class|data class|sealed class|sealed interface|"
                  r"abstract class|open class|fun interface|annotation class|value class)\s+([A-Za-z_]\w*)")
file_lines = {}
for r in ROOTS:
    for d, _, fs in os.walk(os.path.join(ROOT, r)):
        for f in fs:
            if not f.endswith(".kt"):
                continue
            p = os.path.relpath(os.path.join(d, f), ROOT)
            lines = open(os.path.join(ROOT, p), encoding="utf-8", errors="replace").read().split("\n")
            file_lines[p] = lines
            pkg = next((l.split()[1] for l in lines if l.startswith("package ")), "")
            decl_at.setdefault((pkg, f[:-3] + "Kt"), (p, 1))
            for i, l in enumerate(lines, 1):
                m = DECL.match(l)
                if m:
                    decl_at.setdefault((pkg, m.group(1)), (p, i))
# Names used by scripts and resources (reflection, .kts): a hit downgrades confidence.
res_names = set()
for d, dirs, fs in os.walk(ROOT):
    dirs[:] = [x for x in dirs if x not in {"build", ".git", "graphify-out", ".gradle", "docs", ".issues"}]
    for f in fs:
        if f.endswith((".kts", ".json", ".ts", ".lua")) and os.path.getsize(os.path.join(d, f)) < 3_000_000:
            res_names.update(re.findall(r"[A-Za-z_]\w+", open(os.path.join(d, f), errors="replace").read()))

def locate(cls):
    pkg, _, simple = cls.rpartition(".")
    parts = simple.split("$")
    outer = parts[0]
    loc = decl_at.get((pkg, outer))
    if loc and len(parts) > 1 and parts[-1] != "Companion":
        inner = re.compile(r"\b(?:class|object|interface)\s+" + re.escape(parts[-1]) + r"\b")
        hit = next((i for i, l in enumerate(file_lines[loc[0]], 1) if inner.search(l)), None)
        loc = (loc[0], hit) if hit else None
    return loc, outer

GEN = re.compile(r"(synthetic|component\d+\(|copy\(|\$default|access\$|\$lambda|<clinit>|getEntries|"
                 r"write\$Self|serializer\(|\bget[A-Z]\w*\(\)$|\bset[A-Z]\w*\([^,]*\)$|\bis[A-Z]\w*\(\)$|"
                 r"\$annotations\(\))")
rows = []
cur = None
for raw in open(usage):
    line = raw.rstrip("\n")
    if not line.startswith(" "):
        cls = line.rstrip(":")
        whole = not line.endswith(":")
        cur = cls
        if whole:
            simple = cls.rsplit(".", 1)[-1]
            if re.search(r"\$\d|\$\$|WhenMappings|DefaultImpls|\$Companion$|\$serializer|\$special", simple) or \
                    re.search(r"\$[a-z]", simple):
                continue
            loc, outer = locate(cls)
            if loc:
                rows.append(("class", None, loc[0], loc[1], simple, simple.split("$")[-1] in res_names))
        continue
    m = re.match(r"\s+(\d+):(\d+):(.*)$", line)
    if not m:
        continue  # fields and members without line info
    a, b, sig = int(m.group(1)), int(m.group(2)), m.group(3)
    if GEN.search(sig) or "$" in sig.split("(")[0].split()[-1]:
        continue
    name = sig.split("(")[0].split()[-1]
    if name in ("<init>",) or cur.rsplit(".", 1)[-1].endswith("Kt$WhenMappings"):
        continue
    if name == cur.rsplit(".", 1)[-1].split("$")[-1]:
        continue  # constructor
    loc, outer = locate(cur)
    if not loc:
        continue
    rows.append(("method", b - a + 1, loc[0], a, f"{cur.rsplit('.', 1)[-1]}.{name}", name in res_names))

def class_span(p, start):
    lines = file_lines[p]
    depth, seen = 0, False
    for i in range(start - 1, len(lines)):
        s = re.sub(r'"(?:\\.|[^"\\])*"', '""', lines[i])
        s = re.sub(r"'(?:\\.|[^'\\])'", "''", s)
        depth += s.count("{") - s.count("}")
        seen = seen or "{" in s
        if seen and depth <= 0:
            return i - start + 2
        if not seen and i > start - 1 and lines[i].strip() == "":
            return i - start + 1
    return len(lines) - start + 1

def span_end(lines, start):
    depth, seen, paren = 0, False, 0
    indent = len(lines[start - 1]) - len(lines[start - 1].lstrip())
    for i in range(start - 1, len(lines)):
        s = re.sub(r'"(?:\\.|[^"\\])*"', '""', lines[i])
        s = re.sub(r"'(?:\\.|[^'\\])'", "''", s)
        for ch in s:
            if ch == "{": depth += 1; seen = True
            elif ch == "}": depth -= 1
            elif ch == "(": paren += 1
            elif ch == ")": paren -= 1
        if seen and depth <= 0 and paren <= 0:
            return i + 1
        if not seen and paren <= 0:
            nxt = lines[i + 1] if i + 1 < len(lines) else ""
            ni = len(nxt) - len(nxt.lstrip())
            if (not nxt.strip() or ni <= indent) and not s.rstrip().endswith(("=", "(", ",", "{", "->"))                     and not nxt.strip().startswith((".", "?", ")", "{", "=")):
                return i + 1
    return len(lines)

out = []
for kind, n, p, ln, name, hit in rows:
    if "/rhi/gles/" in p:
        continue  # reached only from the Android module, not in this analysis
    lines = file_lines[p]
    if kind == "class":
        if name.endswith("Kt"):
            continue  # file facade: often only inlined consts; its top-level funs are listed as methods
        start = ln
        n = span_end(lines, start) - start + 1
        body = [l.strip() for l in lines[start:start + n - 1] if l.strip() and not l.strip().startswith(("//", "*", "/*"))]
        if all(re.match(r"(const val|(data )?object\b|}|@)", b) for b in body):
            continue  # holds only compile-time constants: inlined at call sites, so unreachable but still used
    else:
        short = name.rsplit(".", 1)[-1]
        rx = re.compile(r"\bfun\s+(?:<[^>]*>\s*)?(?:[\w.<>?, ]+\.)?" + re.escape(short) + r"\s*\(")
        cand = [i for i in range(max(1, ln - 60), min(len(lines), ln + 2) + 1) if rx.search(lines[i - 1])]
        if not cand:
            continue
        start = max(i for i in cand if i <= ln) if any(i <= ln for i in cand) else cand[0]
        head = " ".join(lines[max(0, start - 3):start])
        if re.search(r"\binline\b|@JvmStatic|\boverride\b", lines[start - 1]) or "@JvmStatic" in head:
            continue
        n = span_end(lines, start) - start + 1
        ln = start
    out.append((kind, n, p, ln, name, hit))
# Members inside a whole dead class are already counted.
dead_cls = {(p, ln, n) for k, n, p, ln, _, _ in out if k == "class"}
final = [r for r in out if r[0] == "class" or not any(r[2] == p and a <= r[3] <= a + n for p, a, n in dead_cls)]
final.sort(key=lambda r: -r[1])
with open(OUT, "w") as fh:
    for kind, n, p, ln, name, hit in final:
        fh.write(f"{kind}\t{n}\t{p}:{ln}\t{name}\t{'script/resource-name-hit' if hit else ''}\n")
print(len(final), "rows;", sum(r[1] for r in final), "lines;",
      sum(r[1] for r in final if r[0] == "class"), "in whole classes")
