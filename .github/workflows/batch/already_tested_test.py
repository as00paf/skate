#!/usr/bin/env python3
"""Offline tests of already_tested.py (QA-91): scratch repositories and a fake gh.
Run: .github/workflows/batch/already_tested_test.py"""
import json
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent / "already_tested.py"
# Answers the runs of the commit in the URL, as GitHub does; no FAKE_RUNS: GitHub is down.
FAKE_GH = '''#!/usr/bin/env python3
import json, os, re, sys
if "FAKE_RUNS" not in os.environ: sys.exit("HTTP 503")
assert "event=pull_request" in sys.argv[2] and "/ci.yml/" in sys.argv[2]
print(json.dumps({"workflow_runs": json.loads(os.environ["FAKE_RUNS"]).get(re.search("head_sha=(\\\\w+)", sys.argv[2])[1], [])}))
'''


class AlreadyTestedTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.tmp = Path(tmp.name)
        self.repo = self.tmp / "repo"
        self.repo.mkdir()
        (self.tmp / "gh").write_text(FAKE_GH)
        (self.tmp / "gh").chmod(0o755)
        self.git("init", "-q", "-b", "master")
        self.commit("a.kt", "1")
        self.git("checkout", "-q", "-b", "batch")
        self.head = self.commit("b.kt", "1")
        self.git("checkout", "-q", "master")

    def git(self, *args):
        return subprocess.run(["git", "-c", "user.name=t", "-c", "user.email=t", *args], cwd=self.repo, check=True,
                              capture_output=True, text=True).stdout.strip()

    def commit(self, path, text):
        file = self.repo / path
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(text)
        self.git("add", "-A")
        self.git("commit", "-q", "-m", f"change {path}")
        return self.git("rev-parse", "HEAD")

    def merge(self):
        self.git("merge", "-q", "--no-ff", "-m", "Merge pull request #7 from as00paf/integration/72", "batch")

    def is_tested(self, *conclusions, head=None, github=True, cwd=None):
        """The decision on HEAD, with these conclusions of the head's runs, oldest first; None still runs."""
        runs = [{"run_number": n, "status": "completed" if c else "in_progress", "conclusion": c, "html_url": "u"}
                for n, c in enumerate(conclusions, 1)]
        out = self.tmp / "out"
        out.write_text("")
        env = {**os.environ, "GH": str(self.tmp / "gh"), "GITHUB_SHA": self.git("rev-parse", "HEAD"), "GITHUB_REPOSITORY": "o/r",
               "GITHUB_OUTPUT": str(out), "GITHUB_STEP_SUMMARY": str(self.tmp / "summary")}
        env.pop("FAKE_RUNS", None)
        if github:
            env["FAKE_RUNS"] = json.dumps({head or self.head: runs})
        done = subprocess.run([sys.executable, str(SCRIPT)], cwd=cwd or self.repo, env=env, capture_output=True, text=True)
        self.assertEqual(0, done.returncode, done.stderr)
        self.reason = done.stdout
        return {"tested=true\n": True, "tested=false\n": False}[out.read_text()]

    def test_the_merge_of_a_green_batch_is_tested(self):
        self.merge()
        self.assertTrue(self.is_tested("failure", "success"), self.reason)

    def test_tracker_commits_on_master_meanwhile_count_as_the_same_tree(self):
        self.commit(".issues/tasks/QA-1.md", "x")
        self.commit("docs/backlog-archive.md", "x")
        self.merge()
        self.assertTrue(self.is_tested("success"), self.reason)

    def test_without_a_green_newest_run_of_the_head_it_is_not_tested(self):
        self.merge()
        for runs in [(), ("failure",), ("success", "failure"), ("success", None), ("cancelled",), ("skipped",)]:
            self.assertFalse(self.is_tested(*runs), runs)
        self.assertFalse(self.is_tested("success", head="0" * 40))

    def test_a_direct_push_is_not_tested_whatever_its_message_says(self):
        self.git("merge", "-q", "--ff-only", "batch")
        self.assertFalse(self.is_tested("success"))
        self.git("commit", "-q", "--allow-empty", "-m", "Merge pull request #7 from as00paf/integration/72")
        self.assertFalse(self.is_tested("success"))

    def test_code_on_master_that_the_batch_lacks_is_not_tested(self):
        self.commit("c.kt", "1")
        self.merge()
        self.assertFalse(self.is_tested("success"))
        self.assertIn("c.kt", self.reason)

    def test_code_that_came_and_went_on_master_may_have_been_in_the_run(self):
        self.commit("c.kt", "1")
        self.git("revert", "--no-edit", "HEAD")
        self.merge()
        self.assertEqual("", self.git("diff", "--name-only", "batch", "HEAD"))
        self.assertFalse(self.is_tested("success"))

    def test_master_code_that_the_batch_took_over_was_tested_with_it(self):
        self.commit("c.kt", "1")
        self.git("checkout", "-q", "batch")
        self.git("merge", "-q", "-m", "master into landing", "master")
        head = self.git("rev-parse", "HEAD")
        self.git("checkout", "-q", "master")
        self.commit(".issues/tasks/QA-1.md", "x")
        self.merge()
        self.assertTrue(self.is_tested("success", head=head), self.reason)

    def test_a_merge_with_an_edit_of_its_own_is_not_tested(self):
        self.merge()
        (self.repo / "b.kt").write_text("2")
        self.git("commit", "-q", "-a", "--amend", "--no-edit")
        self.assertFalse(self.is_tested("success"))

    def test_a_code_file_moved_into_the_tracker_is_a_code_change(self):
        self.merge()
        self.git("mv", "a.kt", ".issues.kt")
        self.git("commit", "-q", "--amend", "--no-edit")
        self.assertFalse(self.is_tested("success"))
        (self.repo / ".issues").mkdir()
        self.git("mv", ".issues.kt", ".issues/a.md")
        self.git("commit", "-q", "--amend", "--no-edit")
        self.assertFalse(self.is_tested("success"))

    def test_code_pushed_on_top_of_a_merge_is_not_tested(self):
        self.merge()
        self.commit("a.kt", "2")
        self.assertFalse(self.is_tested("success"))

    def test_what_cannot_be_established_is_not_tested(self):
        self.commit(".issues/x.md", "x")
        self.merge()
        self.assertFalse(self.is_tested(github=False))
        shallow = self.tmp / "shallow"
        self.git("clone", "-q", "--depth", "1", self.repo.as_uri(), str(shallow))
        self.assertFalse(self.is_tested("success", cwd=shallow))


if __name__ == "__main__":
    unittest.main()
