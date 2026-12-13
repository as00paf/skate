"""Writes test-durations.tsv (test class, seconds) from the JUnit XML results of a CI run.

Usage: python3 update_durations.py <reports.zip | test-results dir>... > test-durations.tsv
Several inputs are averaged per class. The CI shards read the file to balance test classes by duration; a class it
does not list is placed by a hash of its name, so the file only needs a refresh when shards drift out of balance.
"""
import os
import sys
import xml.etree.ElementTree as ET
import zipfile


def results(path):
    if zipfile.is_zipfile(path):
        z = zipfile.ZipFile(path)
        for n in z.namelist():
            if "test-results/test/" in n and n.endswith(".xml"):
                yield z.read(n)
    else:
        for root, _, files in os.walk(path):
            for f in files:
                if f.startswith("TEST-") and f.endswith(".xml"):
                    with open(os.path.join(root, f), "rb") as fh:
                        yield fh.read()


times = {}
for arg in sys.argv[1:]:
    for data in results(arg):
        r = ET.fromstring(data)
        times.setdefault(r.get("name").split("$")[0], []).append(float(r.get("time")))
for name, ts in sorted(times.items(), key=lambda kv: (-sum(kv[1]) / len(kv[1]), kv[0])):
    print(f"{name}\t{sum(ts) / len(ts):.1f}")
