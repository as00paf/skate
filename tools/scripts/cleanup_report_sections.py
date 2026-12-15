#!/usr/bin/env python3
"""Render the per-owner sections of docs/audit/cleanup-report.md from candidates.tsv and CPD XML (QA-50).
Dependencies: python3 standard library only; reads the owner map from cleanup_report_merge.py next to it.
Usage: python3 -I tools/scripts/cleanup_report_sections.py <candidates.tsv> <cpd-main50.xml> <cpd-src-prefix> > sections.md"""
import os, sys, xml.etree.ElementTree as ET
from collections import defaultdict

CAND, CPD, PREFIX = sys.argv[1:4]
src = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "cleanup_report_merge.py")).read()
owner_src = src[src.index("def rel("):src.index("# Name occurrence index")]
ns = {"os": os}
exec(owner_src, ns)
owner = ns["owner"]

rows = [l.rstrip("\n").split("\t") for l in open(CAND)][1:]
by = defaultdict(list)
for o, conf, n, loc, kind, name, why, tools in rows:
    by[o].append(dict(conf=conf, n=int(n), loc=loc, kind=kind, name=name, why=why, tools=tools))

dups = defaultdict(list)
root = ET.parse(CPD).getroot()
for d in root.iter():
    if not d.tag.endswith("duplication"):
        continue
    lines = int(d.get("lines"))
    files = [(f.get("path").replace(PREFIX, ""), int(f.get("line"))) for f in d if f.tag.endswith("file")]
    owners = sorted({owner(p) for p, _ in files})
    if "FastNoiseLite" in files[0][0]:
        continue  # vendored port
    dups[owners[0] if len(owners) == 1 else "+".join(owners)].append((lines * (len(files) - 1), lines, files))

SHORT = lambda p: p.replace("/kotlin/com/pafoid/skate/", "/…/")
total = {o: sum(r["n"] for r in v if not r["kind"].startswith("Unused")) for o, v in by.items()}
for o in sorted(by, key=lambda o: -(total[o] + sum(x[0] for x in dups.get(o, [])))):
    v = by[o]
    imports = [r for r in v if r["kind"] == "UnusedImports"]
    other_det = [r for r in v if r["kind"].startswith("Unused") and r["kind"] != "UnusedImports" or r["kind"] in ("UnreachableCode", "UselessCallOnNotNull")]
    decl = [r for r in v if r not in imports and r not in other_det]
    lines = lambda c: sum(r["n"] for r in decl if r["conf"] == c)
    od = dups.get(o, [])
    print(f"### {o}\n")
    print(f"Dead-code candidates: {len(decl)} declarations, {sum(r['n'] for r in decl)} lines "
          f"(high {lines('high')}, medium {lines('medium')}, low {lines('low')}); "
          f"detekt: {len(imports)} unused imports, {len(other_det)} other intra-file findings; "
          f"CPD clones (≥ 50 tokens) inside the domain: {len(od)} groups, ~{sum(x[0] for x in od)} removable lines.\n")
    if decl:
        print("| Lines | Confidence | Candidate | Reason |\n|---:|---|---|---|")
        for r in sorted(decl, key=lambda r: ({"high": 0, "medium": 1, "low": 2}[r["conf"]] > 1, -r["n"]))[:15]:
            print(f"| {r['n']} | {r['conf']} | `{SHORT(r['loc'])}` {r['kind']} `{r['name']}` | {r['why']} |")
        if len(decl) > 15:
            print(f"| … | | {len(decl) - 15} more in `docs/audit/cleanup-candidates.tsv` | |")
        print()
    if other_det:
        print("detekt intra-file findings (high confidence, mostly 1 line each): " + ", ".join(
            f"`{SHORT(r['loc'])}` {r['kind']} `{r['name']}`" for r in sorted(other_det, key=lambda r: r['loc'])[:12])
              + (f", and {len(other_det) - 12} more." if len(other_det) > 12 else ".") + "\n")
    if od:
        print("Duplicate code (CPD):\n")
        print("| Removable | Clone | Locations |\n|---:|---|---|")
        for rem, ln, files in sorted(od, key=lambda x: -x[0])[:6]:
            print(f"| {rem} | {ln} lines × {len(files)} | " + "; ".join(f"`{SHORT(p)}:{a}`" for p, a in files) + " |")
        print()
cross = {k: v for k, v in dups.items() if "+" in k}
if cross:
    print("### Cross-owner clones\n\n| Removable | Owners | Locations |\n|---:|---|---|")
    allc = sorted(((rem, k, files) for k, v in cross.items() for rem, ln, files in v), key=lambda x: -x[0])
    for rem, k, files in allc[:12]:
        print(f"| {rem} | {k} | " + "; ".join(f"`{SHORT(p)}:{a}`" for p, a in files) + " |")
    print()
