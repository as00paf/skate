#!/usr/bin/env python3
"""Offline tests of ci-red.py (QA-90, QA-91) against a fake gh. Run: tools/herdr/ci_red_test.py"""
import json
import os
import subprocess
import sys
import tempfile
import textwrap
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent / "ci-red.py"
FAKE_GH = textwrap.dedent('''\
    #!/usr/bin/env python3
    import json, os, sys
    data = json.loads(os.environ["FAKE_RUNS"])
    if data is None:
        sys.exit("no network")
    if sys.argv[2] == "view":
        print(json.dumps({"jobs": [{"name": "lint", "conclusion": "success"}, {"name": "coverage", "conclusion": "failure"}]}))
    elif sys.argv[1] == "pr":
        print(json.dumps(data["prs"]))
    elif "--commit" in sys.argv:
        print(json.dumps(data["batch"].get(sys.argv[sys.argv.index("--commit") + 1], [])))
    else:
        print(json.dumps(data[sys.argv[sys.argv.index("--event") + 1]]))
''')


def run(n, conclusion, workflow="CI"):
    """Run number [n] (a higher one is newer); an empty conclusion still runs."""
    return {"databaseId": n, "workflowName": workflow, "status": "completed" if conclusion else "in_progress",
            "conclusion": conclusion, "createdAt": f"2026-12-{n:02d}T07:00:00Z", "displayTitle": f"title {n}",
            "headSha": "abcdef0123456", "url": f"https://example/{n}"}


def pr(number, day):
    return {"number": number, "title": f"Round {number}", "headRefOid": f"head{number}", "mergedAt": f"2026-12-{day:02d}T06:59:58Z",
            "url": f"https://example/pull/{number}"}


class CiRedTest(unittest.TestCase):
    def ci_red(self, push, schedule, batch=None):
        """[batch]: the runs of the last merged pull request, #72 of 9 December; #71 was opened later and merged before."""
        batch = [run(8, "success")] if batch is None else batch
        return self.start({"push": push, "schedule": schedule, "prs": [pr(71, 5), pr(72, 9)],
                           "batch": {"head72": batch, "head71": [run(4, "failure")]}})

    def start(self, runs):
        with tempfile.TemporaryDirectory() as d:
            fake = Path(d) / "gh"
            fake.write_text(FAKE_GH)
            fake.chmod(0o755)
            return subprocess.run([sys.executable, str(SCRIPT)], capture_output=True, text=True,
                                  env={**os.environ, "GH": str(fake), "FAKE_RUNS": json.dumps(runs)})

    def test_red_runs_since_the_last_green_one_are_listed_with_their_jobs(self):
        out = self.ci_red([run(9, "success")], [run(8, "failure"), run(7, "cancelled"), run(6, "success"), run(5, "failure")])
        self.assertEqual(1, out.returncode, out.stderr)
        self.assertIn("RED  CI (nightly): 2 red, last green 2026-12-06", out.stdout)
        self.assertIn("[coverage]", out.stdout)
        self.assertIn("https://example/7", out.stdout)
        self.assertNotIn("https://example/5", out.stdout)

    def test_a_green_push_does_not_hide_a_red_nightly_nor_one_workflow_another(self):
        out = self.ci_red([run(9, "success")], [run(9, "success"), run(8, "failure", "Android smoke")])
        self.assertEqual(1, out.returncode)
        self.assertIn("ok   CI (nightly)", out.stdout)
        self.assertIn("RED  Android smoke (nightly): 1 red, no green run", out.stdout)

    def test_a_running_run_neither_hides_a_red_one_nor_counts_as_green(self):
        out = self.ci_red([run(9, ""), run(8, "failure"), run(7, "success")], [run(9, "success")])
        self.assertEqual(1, out.returncode)
        self.assertIn("RED  Master (push): 1 red, last green 2026-12-07; 1 still running", out.stdout)

    def test_nothing_red_since_the_last_green_run_exits_0(self):
        self.assertEqual(0, self.ci_red([run(9, "success"), run(8, "failure")], [run(9, "success")]).returncode)

    def test_the_last_merged_batch_is_reported_by_its_pull_requests_run(self):
        out = self.ci_red([run(9, "success", "Master")], [run(9, "success")], batch=[run(7, "failure"), run(8, "success")])
        self.assertEqual(0, out.returncode, out.stderr)
        self.assertIn("ok   last batch, #72 merged 2026-12-09T06:59Z: Round 72", out.stdout)

    def test_a_cancelled_duplicate_of_the_batchs_run_does_not_count(self):
        for conclusion, code in (("success", 0), ("failure", 1)):
            out = self.ci_red([run(9, "", "Master"), run(8, "success", "Master")], [run(9, "success")],
                              batch=[run(7, conclusion), run(8, "cancelled")])
            self.assertEqual(code, out.returncode, out.stdout)

    def test_a_batch_merged_without_a_green_run_is_red_until_a_push_run_since_is_green(self):
        for batch, shown in ([run(8, "failure")], "CI failure [coverage]"), ([run(8, "")], "CI in_progress"), ([], "no green CI run"):
            out = self.ci_red([run(9, "", "Master"), run(8, "success", "Master")], [run(9, "success")], batch)
            self.assertEqual(1, out.returncode)
            self.assertIn("RED  last batch, #72", out.stdout)
            self.assertIn(shown, out.stdout)
            self.assertEqual(0, self.ci_red([run(9, "success", "Master")], [run(9, "success")], batch).returncode)

    def test_a_push_run_from_before_the_rename_does_not_stay_red(self):
        out = self.ci_red([run(9, "success", "Master"), run(8, "failure", "CI")], [run(9, "success")])
        self.assertEqual(0, out.returncode)
        self.assertNotIn("CI (push)", out.stdout)

    def test_no_answer_from_github_is_never_reported_as_green(self):
        self.assertEqual(2, self.start(None).returncode)
        self.assertEqual(2, self.ci_red([], []).returncode)


if __name__ == "__main__":
    unittest.main()
