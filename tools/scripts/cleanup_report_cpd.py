#!/usr/bin/env python3
"""Summarise a PMD CPD XML report: one row per clone group, biggest removable lines first.
Usage: python3 -I tools/scripts/cleanup_report_cpd.py <cpd.xml> <path-prefix-to-strip> [limit]"""
import re, sys, xml.etree.ElementTree as ET

xmlf, prefix = sys.argv[1], sys.argv[2]
limit = int(sys.argv[3]) if len(sys.argv) > 3 else 40
ns = {"c": "https://pmd-code.org/schema/cpd-report"}
root = ET.parse(xmlf).getroot()
rows = []
for d in root.iter():
    if not d.tag.endswith("duplication"):
        continue
    lines, tokens = int(d.get("lines")), int(d.get("tokens"))
    files = [(f.get("path").replace(prefix, ""), int(f.get("line")), int(f.get("endline") or 0))
             for f in d if f.tag.endswith("file")]
    rows.append((lines * (len(files) - 1), lines, tokens, files))
rows.sort(key=lambda r: -r[0])
total = sum(r[0] for r in rows)
dup = set()
for rem, lines, tokens, files in rows:
    for p, a, b in files[1:]:
        dup.update((p, i) for i in range(a, (b or a + lines - 1) + 1))
print(f"groups={len(rows)} removable_lines~{total} distinct_duplicated_lines={len(dup)}")
for rem, lines, tokens, files in rows[:limit]:
    locs = "; ".join(f"{p}:{a}" for p, a, b in files)
    print(f"{rem}\t{lines}x{len(files)}\t{tokens}t\t{locs}")
