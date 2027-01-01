#!/usr/bin/env python3
"""Offline tests of train.sh (TLG-183): scratch repositories, a local origin and a fake gh. Run: tools/herdr/train.test.sh"""
import json
import subprocess
import sys
import textwrap
import time
import unittest
from pathlib import Path

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent))
import train  # noqa: E402
from land_test import Scratch  # noqa: E402

# gh as train.py uses it, over <fake>/pr.json (the one pull request) and <fake>/ci.json: {commit: verdict}, a verdict
# being "running", "partly" (one check failed, others run), "red" or "green", or a list of runs as run_of() makes them;
# without one no run has started.
FAKE_GH = textwrap.dedent(r'''
    #!/usr/bin/env python3
    import json, os, subprocess, sys
    from pathlib import Path
    fake, args = Path(os.environ["FAKE"]), sys.argv[1:]
    opt = lambda name: args[args.index(name) + 1]
    with open(fake / "gh.log", "a") as f:
        f.write(json.dumps(args) + "\n")
    if (fake / "gh-down").exists():
        (fake / "gh-down").unlink()
        sys.exit("HTTP 502")
    path = fake / "pr.json"
    pr = json.loads(path.read_text()) if path.exists() else None
    ci = json.loads((fake / "ci.json").read_text()) if (fake / "ci.json").exists() else {}
    one = lambda end, **checks: [{"id": 1, "end": end, "checks": {k.replace("_", " "): v for k, v in checks.items()}}]
    named = {"": [], "running": one("", compile="SUCCESS", test=""), "partly": one("", compile="SUCCESS", lint="FAILURE"),
             "red": one("failure", lint="FAILURE", test_3="FAILURE"), "green": one("success", compile="SUCCESS", coverage="SKIPPED")}
    runs_of = lambda sha: (lambda v: named[v] if isinstance(v, str) else v)(ci.get(sha, ""))
    link = lambda run: f"https://github.com/o/r/actions/runs/{run['id']}"
    verb = " ".join(args[:2])
    if verb == "pr list":
        print(json.dumps([{"number": 7, "url": pr["url"]}] if pr and pr["branch"] == opt("--head") else []))
    elif verb == "pr create":
        assert opt("--base") == "master" and not pr
        pr = {"url": "https://github.com/o/r/pull/7", "branch": opt("--head"), "state": "OPEN", "title": opt("--title"),
              "body": Path(opt("--body-file")).read_text()}
        path.write_text(json.dumps(pr))
        print("Creating pull request\n" + pr["url"])
    elif verb == "pr view":
        head = subprocess.run(["git", "ls-remote", "origin", "refs/heads/" + pr["branch"]], capture_output=True, text=True).stdout.split()[0]
        checks = [{"name": name, "status": "COMPLETED" if end else "IN_PROGRESS", "conclusion": end, "detailsUrl": f"{link(run)}/job/{name}"}
                  for run in runs_of(head) for name, end in run["checks"].items()]
        print(json.dumps({"state": pr["state"], "headRefOid": head, "mergeable": "MERGEABLE", "statusCheckRollup": checks}))
    elif verb == "run list":
        print(json.dumps([{"databaseId": run["id"], "event": "pull_request", "status": "completed" if run["end"] else "in_progress",
                           "conclusion": run["end"], "workflowName": run.get("workflow", "CI"), "url": link(run)}
                          for run in runs_of(opt("--commit"))]))
    elif args[:3] == ["api", "-X", "PATCH"]:
        pr.update(title=args[args.index("-f") + 1].removeprefix("title="), body=Path(opt("-F").removeprefix("body=@")).read_text())
        path.write_text(json.dumps(pr))
    else:
        sys.exit("fake gh: " + " ".join(args))
''').lstrip()


def run_of(number, end, workflow="CI", **checks):
    """A CI run; [end] is its conclusion, empty while it runs, and [checks] are its jobs with theirs (test_3 is "test 3")."""
    return {"id": number, "end": end, "workflow": workflow, "checks": {k.replace("_", " "): v for k, v in checks.items()}}


def judge_runs(runs, unlisted=()):
    rollup = [{"name": name, "status": "COMPLETED" if end else "IN_PROGRESS", "conclusion": end,
               "detailsUrl": f"https://github.com/o/r/actions/runs/{r['id']}/job/1"} for r in [*runs, *unlisted] for name, end in r["checks"].items()]
    return train.judge(rollup, [{"databaseId": r["id"], "event": "pull_request", "status": "completed" if r["end"] else "in_progress",
                                 "conclusion": r["end"], "workflowName": r["workflow"], "url": "u"} for r in runs])


DUPLICATE = run_of(53037056083, "cancelled", compile="CANCELLED", test="CANCELLED")


class TrainTest(Scratch):
    def setUp(self):
        super().setUp()
        self.origin = self.tmp / "origin.git"
        self.git(self.tmp, "init", "-q", "--bare", "-b", "master", str(self.origin))
        hook = self.origin / "hooks/post-receive"
        hook.write_text(f"#!/bin/sh\ncat >> {self.fake}/pushes\n")
        hook.chmod(0o755)
        self.git(self.main, "remote", "add", "origin", str(self.origin))
        self.git(self.main, "push", "-q", "origin", "master", "master:refs/heads/integration/71b")
        gh = self.tmp / "gh"
        gh.write_text(FAKE_GH)
        gh.chmod(0o755)
        self.env.update(GH=str(gh), SKATE_TRAIN_POLL="0.05")

    def train(self, *args):
        return subprocess.run([str(self.main / "tools/herdr/train.sh"), *args], cwd=self.main, env=self.env,
                              capture_output=True, text=True, timeout=60)

    def work(self, at, task, path, text):
        """An agent's commit, landed; its merge on landing."""
        sha = self.commit(at, f"{task}: change {path}", {path: text, f"docs/testing/{task}.md": f"1. Look at {task}, @Foo and `@Bar`.\n"})
        r = self.land(at, sha, "--fix")
        self.assertEqual(0, r.returncode, r.stdout)
        return self.tip()

    def ci(self, **verdicts):
        (self.fake / "ci.json").write_text(json.dumps({**{}, **verdicts}))

    def pushes(self):
        """What starts CI: the commits origin got on the batch's branch."""
        lines = (self.fake / "pushes").read_text().splitlines()
        return [new for _, new, ref in map(str.split, lines) if ref == "refs/heads/integration/72"]

    def pr(self):
        return json.loads((self.fake / "pr.json").read_text())

    def merge_pr(self):
        other = self.tmp / "github"
        self.git(self.tmp, "clone", "-q", str(self.origin), str(other))
        for key in ("name", "email"):
            self.git(other, "config", f"user.{key}", "t")
        self.git(other, "merge", "-q", "--no-ff", "-m", "Merge pull request #7", "origin/integration/72")
        self.git(other, "push", "-q", "origin", "master")
        (self.fake / "pr.json").write_text(json.dumps({**self.pr(), "state": "MERGED"}))

    def test_a_batch_leaves_after_eight_tasks_or_two_hours(self):
        self.commit(self.render, "REN-9: x", {"a.txt": "1\n"})
        self.assertEqual(0, self.land(self.render, "HEAD").returncode)
        r = self.train("run", "--wait-max", "0")
        self.assertEqual(75, r.returncode, r.stdout + r.stderr)
        self.assertIn("1 of 8 tasks", r.stdout)
        self.assertFalse((self.fake / "gh.log").exists())
        for n in range(1, 8):
            self.commit(self.audio, f"AUD-{n}: x", {"b.txt": f"{n}\n"})
        self.assertEqual(0, self.land(self.audio, "HEAD").returncode)
        self.assertEqual(75, self.train("run", "--wait-max", "0").returncode)
        self.assertEqual([self.tip()], self.pushes())

    def test_a_batch_names_the_landings_whose_jolt_tests_windows_blocked(self):
        self.work(self.audio, "AUD-1", "b.txt", "1\n")
        (self.fake / "jolt").write_text("a.FooTest")
        merge = self.work(self.render, "REN-1", "a.txt", "1\n")
        line = f"not proven before CI: REN-1 (merge {merge[:9]}); Jolt tests left to CI: FooTest"
        self.assertIn(line, self.train("status").stdout)
        out = self.train("run", "--now", "--wait-max", "0").stdout
        self.assertIn(line, out)
        self.assertNotIn("CI: AUD-1", out)
        self.assertIn("Jolt tests left to CI: FooTest", self.pr()["body"])

    def test_one_old_landing_is_enough(self):
        self.env["GIT_COMMITTER_DATE"] = f"@{int(time.time()) - 7300} +0000"
        self.work(self.render, "REN-1", "a.txt", "1\n")
        del self.env["GIT_COMMITTER_DATE"]
        self.assertEqual(75, self.train("run", "--wait-max", "0").returncode)
        self.assertEqual([self.tip()], self.pushes())

    def test_a_green_batch_is_pushed_once_and_comes_back_after_the_merge(self):
        sent = self.work(self.render, "REN-1", "a.txt", "1\n")
        (self.fake / "gh-down").touch()  # after the push, before the pull request: a second run picks up
        self.assertEqual(70, self.train("run", "--now").returncode)
        self.ci(**{sent: "running"})
        self.assertEqual(75, self.train("run", "--wait-max", "0").returncode)
        pr = self.pr()
        self.assertEqual("Round 72: REN-1", pr["title"])
        self.assertIn("1. Look at REN-1, @\u200bFoo and `@Bar`.", pr["body"])
        # An agent lands while CI runs: the snapshot stays
        self.work(self.audio, "AUD-1", "b.txt", "1\n")
        self.assertEqual(2, self.train("fix").returncode)
        self.ci(**{sent: "green"})
        r = self.train("run")
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertIn(f"gh pr merge 7 --merge --match-head-commit {sent}", r.stdout)
        self.assertEqual(2, self.train("fix").returncode)
        self.assertEqual(2, self.train("merged").returncode)
        self.merge_pr()
        self.git(self.main, "pull", "-q", "--ff-only", "origin", "master")  # as the lead does first
        r = self.train("merged")
        self.assertEqual(0, r.returncode, r.stdout + r.stderr)
        self.assertIn("\n  issues archive REN-1\n", r.stdout)
        self.assertNotIn("AUD-1", r.stdout)
        self.git(self.main, "merge-base", "--is-ancestor", "origin/master", "landing")
        self.assertEqual(["AUD-1"], [t for w in self.status()["landed"] for t in w["tasks"]])
        self.assertEqual([sent], self.pushes())
        log = [json.loads(line)[:2] for line in (self.fake / "gh.log").read_text().splitlines()]
        self.assertEqual(1, log.count(["pr", "create"]))
        self.assertNotIn(["pr", "merge"], log)
        self.assertIn("no batch is out", self.train("status").stdout)

    def test_a_red_batch_stops_landings_names_its_candidates_and_is_fixed_with_one_push(self):
        merges = [self.work(self.render, "REN-1", "a.txt", "1\n"), self.work(self.audio, "AUD-1", "b.txt", "1\n")]
        self.assertEqual(75, self.train("run", "--now", "--wait-max", "0").returncode)
        # The first red check stops landings while other jobs still run
        self.ci(**{merges[1]: "partly"})
        self.assertEqual(75, self.train("run", "--wait-max", "0").returncode)
        self.assertIn("batch 72 is red (lint)", self.status()["stop"]["reason"])
        late = self.commit(self.render, "REN-2: y", {"c.txt": "1\n"})
        self.assertEqual(3, self.land(self.render, late).returncode)
        self.ci(**{merges[1]: "red"})
        r = self.train("run")
        self.assertEqual(1, r.returncode, r.stdout)
        self.assertIn("test 3  https://github.com/o/r/actions/runs/1/job/test 3", r.stdout)
        for merge, task in zip(merges, ("REN-1", "AUD-1")):
            self.assertIn(f"land.sh revert {merge[:9]}   # {task} from", r.stdout)
        self.assertEqual(2, self.train("fix").returncode)  # nothing landed since
        self.assertEqual(0, self.land(self.main, "revert", merges[0][:9]).returncode)
        fixed = self.tip()
        self.ci(**{merges[1]: "red", fixed: "green"})
        r = self.train("fix")
        self.assertEqual(0, r.returncode, r.stdout + r.stderr)
        self.assertEqual([merges[1], fixed], self.pushes())
        self.assertEqual("Round 72: AUD-1", self.pr()["title"])
        self.assertIsNone(self.status()["stop"])
        self.assertEqual(0, self.land(self.render, late).returncode)

    def test_a_cancelled_duplicate_run_is_no_verdict(self):
        sent = self.work(self.render, "REN-1", "a.txt", "1\n")
        real = 53037056177
        self.ci(**{sent: [DUPLICATE, run_of(real, "", compile="SUCCESS", test_1="")]})
        r = self.train("run", "--now", "--wait-max", "0")
        self.assertEqual(75, r.returncode, r.stdout + r.stderr)
        self.assertIsNone(self.status()["stop"])
        self.ci(**{sent: [DUPLICATE, run_of(real, "", compile="SUCCESS", test_1="", test_3="FAILURE")]})
        self.assertEqual(75, self.train("run", "--wait-max", "0").returncode)
        self.assertIn("is red (test 3)", self.status()["stop"]["reason"])
        # Its failed job runs again: the stop stays, but no longer names what failed before
        self.ci(**{sent: [DUPLICATE, run_of(real, "", compile="SUCCESS", test_1="", test_3="")]})
        self.assertEqual(75, self.train("run", "--wait-max", "0").returncode)
        self.assertIn(f"was red, no verdict on {sent[:9]} yet", self.status()["stop"]["reason"])
        self.ci(**{sent: [DUPLICATE, run_of(real, "failure", compile="SUCCESS", test_1="FAILURE", test_3="SUCCESS")]})
        r = self.train("run")
        self.assertEqual(1, r.returncode, r.stdout)
        self.assertIn("is red (test 1)", self.status()["stop"]["reason"])
        self.assertNotIn(str(DUPLICATE["id"]), r.stdout)
        self.ci(**{sent: [DUPLICATE, run_of(real, "success", compile="SUCCESS", test_1="SUCCESS", test_3="SUCCESS")]})
        r = self.train("run")
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertIsNone(self.status()["stop"])
        self.assertIn(f"  test  https://github.com/o/r/actions/runs/{DUPLICATE['id']}/job/test\n", r.stdout)
        self.assertNotIn("  compile  ", r.stdout)

    def test_a_commit_whose_only_run_was_cancelled_is_neither_green_nor_red(self):
        sent = self.work(self.render, "REN-1", "a.txt", "1\n")
        self.ci(**{sent: [DUPLICATE]})
        self.assertEqual(75, self.train("run", "--now", "--wait-max", "0").returncode)  # its other run may not be listed yet
        r = self.train("run")
        self.assertEqual(70, r.returncode, r.stdout + r.stderr)
        self.assertIn(f"gh run rerun {DUPLICATE['id']}", r.stdout)
        self.assertNotIn("gh pr merge", r.stdout)
        self.assertIsNone(self.status()["stop"])
        self.assertIn(", cancelled", self.train("status").stdout)

    def test_only_the_newest_run_that_was_not_cancelled_counts(self):
        good, bad = {"test": "SUCCESS"}, {"test": "FAILURE"}
        cases = {
            "newer red": ([run_of(1, "success", **good), run_of(2, "failure", **bad)], True, True),
            "newer green": ([run_of(1, "failure", **bad), run_of(2, "success", **good)], False, True),
            "newer runs": ([run_of(1, "success", **good), run_of(2, "", test="")], False, False),
            "cancelled after a failure": ([run_of(1, "success", **good), run_of(2, "cancelled", **bad)], True, True),
            "being cancelled": ([run_of(1, "", test="CANCELLED")], False, False),
            "a job over its time": ([run_of(1, "failure", test="CANCELLED")], True, True),
            "red without checks": ([run_of(1, "failure")], True, True),
            "green without checks": ([run_of(1, "success")], False, False),
            "every job skipped": ([run_of(1, "skipped", test="SKIPPED")], True, True),
            "CI is missing": ([run_of(1, "success", "ffmpeg", build="SUCCESS")], False, False),
            "another workflow is red": ([run_of(1, "success", **good), run_of(2, "failure", "ffmpeg", build="FAILURE")], True, True),
        }
        for name, (runs, red, done) in cases.items():
            with self.subTest(name):
                now = judge_runs(runs)
                self.assertEqual((red, done), (bool(now["failed"]), now["done"]))
        now = judge_runs([run_of(1, "success", **good)], unlisted=[run_of(2, "", test="CANCELLED")])
        self.assertEqual(([], False), (now["failed"], now["done"]))

    def test_a_task_that_is_not_on_master_as_a_whole_is_not_archived(self):
        off = self.work(self.render, "REN-1", "a.txt", "1\n")
        self.work(self.render, "REN-2", "c.txt", "1\n")
        sent = self.work(self.audio, "AUD-1", "b.txt", "1\n")
        self.ci(**{sent: "green"})
        self.assertEqual(0, self.train("run", "--now").returncode)
        self.assertEqual(0, self.land(self.main, "revert", off[:9]).returncode)
        self.work(self.audio, "AUD-1", "b.txt", "2\n")
        self.merge_pr()
        r = self.train("merged")
        self.assertIn("\n  issues archive REN-2\nNot yet: REN-1, AUD-1 (", r.stdout, r.stderr)

    def test_code_that_reached_master_meanwhile_is_tested_with_the_batch_first(self):
        sent = self.work(self.render, "REN-1", "a.txt", "1\n")
        self.ci(**{sent: "green"})
        self.commit(self.main, "chore(backlog): x", {".issues/X-1.md": "done\n"})
        self.git(self.main, "push", "-q", "origin", "master")
        self.assertEqual(0, self.train("run", "--now").returncode)  # the tracker alone changes nothing CI tests
        self.commit(self.main, "a direct fix", {"z.txt": "1\n"})
        self.git(self.main, "push", "-q", "origin", "master")
        r = self.train("run")
        self.assertEqual(2, r.returncode)
        self.assertIn("z.txt", r.stdout)
        self.assertNotIn("gh pr merge", r.stdout)
        self.assertEqual(0, self.land(self.main, "master").returncode)
        self.ci(**{sent: "green", self.tip(): "green"})
        self.assertEqual(0, self.train("fix").returncode)
        self.assertEqual([sent, self.tip()], self.pushes())


if __name__ == "__main__":
    unittest.main()
