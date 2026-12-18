"""Counts the tests each Gradle module ran on CI and fails when a module with test sources ran none.

Usage:
  python3 check_test_totals.py count <repo root> <out.json>   (in each test job, after its tests)
  python3 check_test_totals.py check <repo root> <totals.json>...   (once, over every job's counts)

count sums the JUnit XML results under every <module>/build/test-results into {module: [tests, skipped]}, keyed by
the module's directory ("" for the root project). check adds the jobs' counts, prints them per module (also to
$GITHUB_STEP_SUMMARY), and exits 1 when a module of settings.gradle has Kotlin or Java test sources but no test ran:
CI's test jobs run on classes compiled elsewhere, so a module left out of the compile or the class archive runs as
empty instead of failing. Standard library only.
"""
import json
import os
import re
import sys
import xml.etree.ElementTree as ET

SKIPPED_DIRS = {"build", ".gradle", ".git", "node_modules", "graphify-out"}


def modules(repo):
    """The module directories of settings.gradle, the root ("") first, and its included builds' (TLG-140:
    includeBuild('services/online'), whose tests the online job runs)."""
    found = [""]
    with open(os.path.join(repo, "settings.gradle"), encoding="utf-8") as f:
        for line in f:
            if line.lstrip().startswith("//"):
                continue
            for path in re.findall(r"includeBuild\s*\(?\s*['\"]([\w./-]+)['\"]", line):
                if path not in found:
                    found.append(path)
            for args in re.findall(r"include(?!Build)\s*\(?([^)\n]*)", line):
                for path in re.findall(r"['\"]:([\w:-]+)['\"]", args):
                    module = path.replace(":", "/")
                    if module not in found:
                        found.append(module)
    return found


def has_test_sources(repo, module):
    test = os.path.join(repo, module, "src", "test")
    for root, dirs, files in os.walk(test):
        dirs[:] = [d for d in dirs if d not in SKIPPED_DIRS]
        if any(f.endswith((".kt", ".java")) for f in files):
            return True
    return False


def count(repo):
    totals = {}
    for module in modules(repo):
        results = os.path.join(repo, module, "build", "test-results")
        for root, _, files in os.walk(results):
            for f in files:
                if f.startswith("TEST-") and f.endswith(".xml"):
                    suite = ET.parse(os.path.join(root, f)).getroot()
                    t = totals.setdefault(module, [0, 0])
                    t[0] += int(suite.get("tests", 0))
                    t[1] += int(suite.get("skipped", 0))
    return totals


def check(repo, counts):
    merged = {}
    for c in counts:
        for module, (tests, skipped) in c.items():
            t = merged.setdefault(module, [0, 0])
            t[0] += tests
            t[1] += skipped
    rows, empty = [], []
    for module in modules(repo):
        sources = has_test_sources(repo, module)
        tests, skipped = merged.get(module, [0, 0])
        if sources and tests == 0:
            empty.append(module or "(root)")
        if sources or tests:
            rows.append(f"| {module or '(root)'} | {tests} | {skipped} |")
    table = "\n".join(["| Module | Tests | Skipped |", "|---|---|---|"] + rows)
    total = sum(t for t, _ in merged.values())
    report = f"{table}\n\nAll modules: {total} tests.\n"
    if empty:
        report += f"\n**No test ran in {', '.join(empty)}**, though it has test sources: is it compiled and packed?\n"
    return report, empty


def main(argv):
    if len(argv) >= 3 and argv[0] == "count":
        with open(argv[2], "w", encoding="utf-8") as f:
            json.dump(count(argv[1]), f, sort_keys=True)
        return 0
    if len(argv) >= 3 and argv[0] == "check":
        counts = []
        for path in argv[2:]:
            with open(path, encoding="utf-8") as f:
                counts.append(json.load(f))
        report, empty = check(argv[1], counts)
        print(report)
        summary = os.environ.get("GITHUB_STEP_SUMMARY")
        if summary:
            with open(summary, "a", encoding="utf-8") as f:
                f.write(report)
        return 1 if empty else 0
    print(__doc__, file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
