#!/usr/bin/env python3
"""Offline tests of land.sh (TLG-182) in scratch repositories, with a fake build.sh. Run: tools/herdr/land.test.sh"""
import json
import os
import shutil
import signal
import subprocess
import tempfile
import textwrap
import time
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent

# Logs "<verb and options>" and the commit it runs on. A Kotlin file holding BROKEN fails the check; while <fake>/hold
# exists a compile stays "running"; <fake>/exit is the exit code of the next call. The doc tests rewrite docs/cli.md.
FAKE_BUILD = textwrap.dedent(r'''
    #!/usr/bin/env bash
    echo "$(git rev-parse HEAD) $*" >> "$FAKE/calls"
    if [[ -f "$FAKE/exit" ]]; then code=$(<"$FAKE/exit"); rm "$FAKE/exit"; exit "$code"; fi
    case "$1" in
      compile)
        mkdir "$FAKE/busy" || { echo "two builds at once" >> "$FAKE/overlap"; exit 1; }
        echo "job J1 submitted"
        while [[ -f "$FAKE/hold" ]]; do sleep 0.05; done
        rmdir "$FAKE/busy" ;;
      cancel) rm -f "$FAKE/hold" ;;
      test)
        cat ops/*.txt > new.tmp
        if cmp -s new.tmp docs/cli.md; then rm new.tmp; else mv new.tmp docs/cli.md; echo "FAILED CliDocsTest: stale"; exit 1; fi ;;
      check)
        if grep -rq BROKEN src; then echo "FAILED a.FooTest > works(): BROKEN"; exit 1; fi
        echo "DONE line: (check: J2)" ;;
    esac
''').lstrip()


class Scratch(unittest.TestCase):
    """A repository with the agents render and audio, landing started, and helpers; train_test.py uses it too."""
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp(prefix="land-test-")).resolve()
        self.addCleanup(shutil.rmtree, self.tmp, ignore_errors=True)
        self.main = self.tmp / "skate"
        self.trees = self.tmp / "skate-worktrees"
        self.fake = self.tmp / "fake"
        self.fake.mkdir()
        self.env = {k: v for k, v in os.environ.items() if not k.startswith(("GIT_", "SKATE_"))}
        self.env.update(FAKE=str(self.fake), SKATE_LANDING_HOME=str(self.tmp / "state"))
        self.git(self.tmp, "init", "-q", "-b", "master", str(self.main))
        self.git(self.main, "config", "user.name", "t")
        self.git(self.main, "config", "user.email", "t@t")
        tools = self.main / "tools/herdr"
        shutil.copytree(HERE / "shims", tools / "shims")
        for name in ("land.sh", "land.py", "train.sh", "train.py", "builder.py"):
            shutil.copy2(HERE / name, tools / name)
        (tools / "build.sh").write_text(FAKE_BUILD)
        for script in ("build.sh", "shims/git"):
            (tools / script).chmod(0o644)  # as the repository holds them
        self.commit(self.main, "base", {
            "src/main/kotlin/a/Foo.kt": "package a\n\nclass Foo\n", "src/main/kotlin/a/Bar.kt": "package a\n\nclass Bar\n",
            "src/test/kotlin/a/FooTest.kt": "package a\n\nclass FooTest {\n    @Test\n    fun works() = Foo()\n}\n",
            "src/test/kotlin/a/BarTest.kt": "package a\n\nclass BarTest {\n    @Test\n    fun works() = Bar()\n}\n",
            "docs/cli.md": "base\n", "ops/a.txt": "base\n", ".issues/X-1.md": "todo\n"})
        for agent in ("render", "audio"):
            self.git(self.main, "worktree", "add", "-q", "-b", f"agents/{agent}", str(self.trees / agent))
        self.render, self.audio = self.trees / "render", self.trees / "audio"
        self.assertEqual(0, self.land(self.main, "start").returncode)

    def git(self, at, *args):
        return subprocess.run(["git", *args], cwd=at, env=self.env, check=True, capture_output=True, text=True).stdout.strip()

    def commit(self, at, subject, files):
        for path, text in files.items():
            (at / path).parent.mkdir(parents=True, exist_ok=True)
            (at / path).write_text(text)
        self.git(at, "add", "-A")
        self.git(at, "commit", "-qm", subject)
        return self.git(at, "rev-parse", "HEAD")

    def command(self, at, *args):
        return [str(at / "tools/herdr/land.sh"), *args]

    def land(self, at, *args):
        return subprocess.run(self.command(at, *args), cwd=at, env=self.env, capture_output=True, text=True, timeout=60)

    def tip(self):
        return self.git(self.main, "rev-parse", "landing")

    def on_landing(self, path):
        return self.git(self.main, "show", f"landing:{path}")

    def status(self):
        return json.loads(self.land(self.main, "status", "--json").stdout)

    def calls(self):
        path = self.fake / "calls"
        return [line.split(" ", 1) for line in path.read_text().splitlines()] if path.exists() else []

    def hold(self):
        (self.fake / "hold").touch()

    def until(self, what):
        end = time.monotonic() + 20
        while not what():
            self.assertLess(time.monotonic(), end, "waited too long")
            time.sleep(0.05)


class LandTest(Scratch):
    def test_a_clean_landing_is_one_merge_and_leaves_every_other_checkout_alone(self):
        done = self.commit(self.render, "REN-1: a better Foo", {"src/main/kotlin/a/Foo.kt": "package a\n\nclass Foo // 1\n",
                                                                  "docs/testing/REN-1.md": "look\n"})
        self.commit(self.render, "REN-2: not finished", {"src/main/kotlin/a/Bar.kt": "BROKEN\n"})
        (self.render / "src/main/kotlin/a/Foo.kt").write_text("uncommitted\n")
        (self.render / "new.txt").write_text("untracked\n")
        before = [(self.git(t, "status", "--porcelain"), self.git(t, "rev-parse", "HEAD"))
                  for t in (self.main, self.render, self.audio)]
        old = self.tip()
        r = self.land(self.render, done[:10])
        self.assertEqual(0, r.returncode, r.stdout + r.stderr)
        self.assertIn(f"LANDED: {done[:9]} is on landing", r.stdout)
        self.assertNotIn("DONE line", r.stdout)
        self.assertEqual([old, done], self.git(self.main, "rev-parse", "landing^@").split())
        self.assertEqual(before, [(self.git(t, "status", "--porcelain"), self.git(t, "rev-parse", "HEAD"))
                                  for t in (self.main, self.render, self.audio)])
        # Everything ran on the merge that is now landing; only the tests of what changed
        self.assertEqual([[self.tip(), "compile"], [self.tip(), "check --no-fix --tests a.FooTest"]], self.calls())
        landed, = self.status()["landed"]
        self.assertEqual((["REN-1"], "agents/render", done, ["docs/testing/REN-1.md"], ["REN-1: a better Foo"]),
                         tuple(landed[k] for k in ("tasks", "branch", "sha", "testing", "subjects")))
        self.assertIn("already on landing", self.land(self.render, done).stdout)
        # Once master holds it, it is no longer waiting for a batch
        self.git(self.main, "merge", "-q", "--ff-only", "landing")
        self.assertEqual([], self.status()["landed"])

    def test_a_conflict_names_the_files_and_builds_nothing(self):
        first = self.commit(self.render, "REN-1: x", {"src/main/kotlin/a/Foo.kt": "class Foo(val a: Int)\n"})
        second = self.commit(self.audio, "AUD-1: y", {"src/main/kotlin/a/Foo.kt": "class Foo(val b: Int)\n"})
        self.assertEqual(0, self.land(self.render, first).returncode)
        tip, calls = self.tip(), self.calls()
        r = self.land(self.audio, second)
        self.assertEqual(1, r.returncode)
        self.assertIn("  src/main/kotlin/a/Foo.kt\n", r.stdout)
        self.assertIn("NOT LANDED", r.stdout)
        self.assertEqual((tip, calls), (self.tip(), self.calls()))

    def test_a_red_check_leaves_landing_and_the_next_one_lands(self):
        tip = self.tip()
        r = self.land(self.render, self.commit(self.render, "REN-1: x", {"src/main/kotlin/a/Foo.kt": "class Foo // BROKEN\n"}))
        self.assertEqual(1, r.returncode)
        self.assertIn("FAILED a.FooTest > works()", r.stdout)
        self.assertEqual(tip, self.tip())
        other = self.commit(self.audio, "AUD-1: y", {"src/main/kotlin/a/Bar.kt": "class Bar // 2\n"})
        (self.fake / "exit").write_text("70")
        self.assertEqual(70, self.land(self.audio, other).returncode)
        self.assertEqual(tip, self.tip())
        self.assertEqual(0, self.land(self.audio, other).returncode)
        self.assertNotIn("BROKEN", self.on_landing("src/main/kotlin/a/Foo.kt"))

    def test_two_agents_at_once_land_one_after_the_other(self):
        shas = [(self.render, self.commit(self.render, "REN-1: x", {"src/main/kotlin/a/Foo.kt": "class Foo // 1\n"})),
                (self.audio, self.commit(self.audio, "AUD-1: y", {"src/main/kotlin/a/Bar.kt": "class Bar // 1\n"}))]
        self.hold()
        procs = [subprocess.Popen(self.command(at, sha), cwd=at, env=self.env, stdout=subprocess.PIPE, text=True)
                 for at, sha in shas]
        self.until(lambda: self.calls() and sorted(r["state"] for r in self.status()["running"]) == ["landing", "waiting"])
        (self.fake / "hold").unlink()
        for p in procs:
            self.assertIn("LANDED: ", p.communicate(timeout=60)[0])
            self.assertEqual(0, p.returncode)
        self.assertFalse((self.fake / "overlap").exists())
        self.assertEqual({"REN-1", "AUD-1"}, {t for w in self.status()["landed"] for t in w["tasks"]})
        self.assertEqual(("class Foo // 1", "class Bar // 1"),
                         (self.on_landing("src/main/kotlin/a/Foo.kt"), self.on_landing("src/main/kotlin/a/Bar.kt")))

    def test_the_stop_blocks_landings_but_not_the_fix(self):
        work = self.commit(self.render, "REN-1: x", {"src/main/kotlin/a/Foo.kt": "class Foo // 1\n"})
        fix = self.commit(self.audio, "AUD-1: the fix", {"src/main/kotlin/a/Bar.kt": "class Bar // 1\n"})
        tip = self.tip()
        # Set while a landing runs: its green check does not move landing
        self.hold()
        p = subprocess.Popen(self.command(self.render, work), cwd=self.render, env=self.env, stdout=subprocess.PIPE, text=True)
        self.until(self.calls)
        self.assertEqual(0, self.land(self.main, "stop", "batch 72 is red").returncode)
        (self.fake / "hold").unlink()
        self.assertIn("batch 72 is red", p.communicate(timeout=60)[0])
        self.assertEqual((3, tip), (p.returncode, self.tip()))
        self.assertEqual("batch 72 is red", self.status()["stop"]["reason"])
        r = self.land(self.render, work)
        self.assertEqual((3, tip), (r.returncode, self.tip()))
        self.assertIn("batch 72 is red", r.stdout)
        self.assertEqual(0, self.land(self.audio, fix, "--fix").returncode)
        self.assertEqual(0, self.land(self.main, "resume").returncode)
        self.assertEqual(0, self.land(self.render, work).returncode)
        self.assertIsNone(self.status()["stop"])

    def test_tracker_commits_on_master_are_taken_over(self):
        first = self.commit(self.render, "REN-1: x", {"src/main/kotlin/a/Foo.kt": "class Foo // 1\n"})
        self.assertEqual(0, self.land(self.render, first).returncode)
        self.commit(self.main, "chore(backlog): X-1 done", {".issues/X-1.md": "done\n"})
        second = self.commit(self.audio, "AUD-1: y", {"src/main/kotlin/a/Bar.kt": "class Bar // 1\n"})
        r = self.land(self.audio, second)
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertEqual("done", self.on_landing(".issues/X-1.md"))
        self.assertEqual([["REN-1"], ["AUD-1"]], [w["tasks"] for w in self.status()["landed"]])

    def test_a_crashed_landing_leaves_landing_whole_and_the_next_one_recovers(self):
        work = self.commit(self.render, "REN-1: x", {"src/main/kotlin/a/Foo.kt": "class Foo // 1\n"})
        tip = self.tip()
        self.hold()
        r = self.land(self.render, work, "--wait-max", "0")
        self.assertEqual(75, r.returncode)
        run_id = self.status()["running"][0]["id"]
        self.until(self.calls)
        runner = subprocess.run(["pgrep", "-f", f"land[.]py run {run_id}"], capture_output=True, text=True).stdout.split()
        self.assertEqual(1, len(runner))
        os.kill(int(runner[0]), signal.SIGKILL)
        r = self.land(self.render, "wait", run_id)
        self.assertEqual((70, tip), (r.returncode, self.tip()))
        self.assertIn("ended halfway", r.stdout)
        wt = self.trees / "landing"
        (Path(self.git(wt, "rev-parse", "--absolute-git-dir")) / "index.lock").touch()
        (wt / "src/main/kotlin/a/Bar.kt").write_text("half written")
        (wt / "left.txt").touch()
        r = self.land(self.render, work)
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertIn(f"recovering: landing {run_id}", r.stdout)
        self.assertIn("cancel J1", [c for _, c in self.calls()])
        self.assertEqual("", self.git(wt, "status", "--porcelain"))

    def test_a_reverted_landing_is_off_and_its_owner_can_land_it_again(self):
        first = self.commit(self.render, "REN-1: x", {"src/main/kotlin/a/Foo.kt": "class Foo // 1\n"})
        second = self.commit(self.audio, "AUD-1: y", {"src/main/kotlin/a/Bar.kt": "class Bar // 1\n"})
        for at, sha in ((self.render, first), (self.audio, second)):
            self.assertEqual(0, self.land(at, sha).returncode)
        merge = self.status()["landed"][0]["commit"]
        self.land(self.main, "stop", "red")  # a revert is how it turns green
        r = self.land(self.main, "revert", merge[:9])
        self.assertEqual(0, r.returncode, r.stdout)
        self.land(self.main, "resume")
        self.assertEqual("package a\n\nclass Foo", self.on_landing("src/main/kotlin/a/Foo.kt"))
        self.assertEqual("class Bar // 1", self.on_landing("src/main/kotlin/a/Bar.kt"))
        revert = self.tip()
        self.assertEqual([revert, ""], [w["reverted"] for w in self.status()["landed"]])
        self.assertEqual([revert, "check --no-fix --tests a.FooTest"], self.calls()[-1])
        r = self.land(self.render, first)
        self.assertEqual(2, r.returncode)
        self.assertIn(f"git revert {revert[:9]}", r.stdout)
        # As that message says
        self.git(self.render, "merge", "-q", "landing")
        self.git(self.render, "revert", "--no-edit", revert)
        self.assertEqual(0, self.land(self.render, "HEAD").returncode)
        self.assertEqual("class Foo // 1", self.on_landing("src/main/kotlin/a/Foo.kt"))

    def test_generated_docs_are_regenerated_not_merged(self):
        first = self.commit(self.render, "REN-1: x", {"ops/b.txt": "render\n", "docs/cli.md": "base\nrender\n"})
        second = self.commit(self.audio, "AUD-1: y", {"ops/c.txt": "audio\n", "docs/cli.md": "base\naudio\n"})
        self.assertEqual(0, self.land(self.render, first).returncode)
        old = self.tip()
        r = self.land(self.audio, second)
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertEqual("base\nrender\naudio", self.on_landing("docs/cli.md"))
        self.assertEqual([old, second], self.git(self.main, "rev-parse", "landing^@").split())
        self.assertEqual([self.tip(), "check --no-fix --tests com.pafoid.skate.cli.CliDocsTest"], self.calls()[-1])

    def test_it_never_touches_a_worktree_that_is_not_its_own(self):
        work = self.commit(self.render, "REN-1: x", {"src/main/kotlin/a/Foo.kt": "class Foo // 1\n"})
        wt, tip = self.trees / "landing", self.tip()
        # Someone works in the landing worktree on a branch, then has landing itself checked out
        for branch in (["-c", "agents/other"], ["landing"]):
            self.git(wt, "switch", "-q", *branch)
            (wt / "src/main/kotlin/a/Foo.kt").write_text("someone's work\n")
            self.assertEqual(70, self.land(self.render, work).returncode)
            self.assertEqual("someone's work\n", (wt / "src/main/kotlin/a/Foo.kt").read_text())
            self.git(wt, "checkout", "-q", "--", ".")
        self.assertEqual((tip, []), (self.tip(), self.calls()))


if __name__ == "__main__":
    unittest.main()
