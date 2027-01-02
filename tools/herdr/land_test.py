#!/usr/bin/env python3
"""Offline tests of land.sh (TLG-182) in scratch repositories, with a fake build.sh. Run: tools/herdr/land.test.sh"""
import json
import os
import re
import shutil
import signal
import subprocess
import sys
import tempfile
import textwrap
import time
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import land  # noqa: E402

# Logs "<verb and options>" and the commit it runs on. A Kotlin file holding BROKEN fails the job; while <fake>/hold
# exists the landing job stays "running"; <fake>/exit is the exit code of the next call. The doc tests rewrite docs/cli.md.
FAKE_BUILD = textwrap.dedent(r'''
    #!/usr/bin/env bash
    [[ "$1" == docs ]] || echo "$(git rev-parse HEAD) $*" >> "$FAKE/calls"
    if [[ -f "$FAKE/jolt" ]]; then echo "Jolt untested: $(<"$FAKE/jolt")"; rm "$FAKE/jolt"; exit 71; fi
    if [[ -f "$FAKE/exit" ]]; then code=$(<"$FAKE/exit"); rm "$FAKE/exit"; exit "$code"; fi
    case "$1" in
      land)
        mkdir "$FAKE/busy" || { echo "two builds at once" >> "$FAKE/overlap"; exit 1; }
        echo "job J1 submitted"
        while [[ -f "$FAKE/hold" ]]; do sleep 0.05; done
        rmdir "$FAKE/busy"
        mkdir -p build/test-results/test
        for t in ${TOOK:-}; do echo "<testsuite name=\"a.$t\" tests=\"1\" time=\"61.5\">" > "build/test-results/test/$t.xml"; done
        if grep -rq BROKEN src; then echo "FAILED a.FooTest > works(): BROKEN"; exit 1; fi
        if [[ "$*" == *CliDocsTest* ]]; then "$0" docs; fi ;;
      cancel) rm -f "$FAKE/hold" ;;
      test | docs)
        cat ops/*.txt > new.tmp
        if cmp -s new.tmp docs/cli.md; then rm new.tmp; else mv new.tmp docs/cli.md; echo "FAILED CliDocsTest: stale"; exit 1; fi ;;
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
    blocked_next = ""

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
        self.assertEqual([old, done], self.git(self.main, "rev-parse", "landing^@").split())
        self.assertEqual(before, [(self.git(t, "status", "--porcelain"), self.git(t, "rev-parse", "HEAD"))
                                  for t in (self.main, self.render, self.audio)])
        # Everything ran on the merge that is now landing; only the tests of what changed
        self.assertEqual([[self.tip(), "land --tests a.FooTest"]], self.calls())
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

    def test_a_landing_whose_jolt_tests_windows_blocked_lands_and_names_them(self):
        sha = self.commit(self.render, "REN-1: x", {"src/main/kotlin/a/Foo.kt": "class Foo // 1\n"})
        (self.fake / "jolt").write_text("a.FooTest, a.BarTest")
        r = self.land(self.render, sha)
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertIn("Left to CI: a.FooTest, a.BarTest", r.stdout)
        message = self.git(self.main, "log", "-1", "--format=%B", "landing")
        self.assertIn("Landed-Task: REN-1\nJolt-Untested: a.FooTest\nJolt-Untested: a.BarTest\n", message)
        other = self.commit(self.audio, "AUD-1: y", {"src/main/kotlin/a/Bar.kt": "class Bar // 2\n"})
        self.assertEqual(0, self.land(self.audio, other).returncode)
        self.assertEqual([(["REN-1"], ["a.BarTest", "a.FooTest"]), (["AUD-1"], [])],
                         [(w["tasks"], w["untested"]) for w in self.status()["landed"]])
        self.assertIn("Jolt tests left to CI: BarTest, FooTest", self.land(self.main, "status").stdout)

    def test_two_agents_at_once_never_build_at_once(self):
        shas = [(self.render, self.commit(self.render, "REN-1: x", {"src/main/kotlin/a/Foo.kt": "class Foo // 1\n"})),
                (self.audio, self.commit(self.audio, "AUD-1: y", {"src/main/kotlin/a/Bar.kt": "class Bar // 1\n"}))]
        self.hold()
        procs = [subprocess.Popen(self.command(at, sha), cwd=at, env=self.env, stdout=subprocess.PIPE, text=True)
                 for at, sha in shas]
        self.until(lambda: self.calls() and len(self.status()["running"]) == 2)
        (self.fake / "hold").unlink()
        for p in procs:
            self.assertIn("LANDED: ", p.communicate(timeout=60)[0])
            self.assertEqual(0, p.returncode)
        self.assertFalse((self.fake / "overlap").exists())
        self.assertEqual({"REN-1", "AUD-1"}, {t for w in self.status()["landed"] for t in w["tasks"]})
        self.assertEqual(("class Foo // 1", "class Bar // 1"),
                         (self.on_landing("src/main/kotlin/a/Foo.kt"), self.on_landing("src/main/kotlin/a/Bar.kt")))

    def share(self, *landings):
        """Lands [(worktree, commit)] at once while another landing holds the lock, so they wait together; their
        (exit code, output)."""
        self.hold()
        first = self.commit(self.main, "x", {"tools/x.kt": "x\n"})
        self.git(self.main, "branch", "-f", "agents/first", first)
        self.git(self.main, "reset", "-q", "--keep", "HEAD~1")
        procs = [subprocess.Popen(self.command(self.main, first), cwd=self.main, env=self.env, stdout=subprocess.DEVNULL)]
        self.until(self.calls)
        for n, (at, sha) in enumerate(landings, 2):
            procs.append(subprocess.Popen(self.command(at, sha), cwd=at, env=self.env, stdout=subprocess.PIPE, text=True))
            self.until(lambda: len(self.status()["running"]) == n)
        (self.fake / "calls").unlink()
        if self.blocked_next:  # the first landing's build runs already
            (self.fake / "jolt").write_text(self.blocked_next)
        (self.fake / "hold").unlink()
        self.assertEqual(0, procs[0].wait(timeout=60))
        outs = [p.communicate(timeout=60)[0] for p in procs[1:]]
        self.until(lambda: not self.status()["running"])
        self.assertFalse((self.fake / "overlap").exists())
        return [(p.returncode, out) for p, out in zip(procs[1:], outs)]

    def test_blocked_jolt_tests_count_for_every_landing_of_a_shared_check(self):
        first = self.commit(self.render, "REN-1: x", {"src/main/kotlin/a/Foo.kt": "class Foo // 1\n"})
        second = self.commit(self.audio, "AUD-1: y", {"src/main/kotlin/a/Bar.kt": "class Bar // 1\n"})
        self.blocked_next = "a.FooTest"
        self.assertEqual([0, 0], [code for code, _ in self.share((self.render, first), (self.audio, second))])
        self.assertEqual({"REN-1": ["a.FooTest"], "AUD-1": ["a.FooTest"]},
                         {w["tasks"][0]: w["untested"] for w in self.status()["landed"] if w["tasks"]})

    def test_waiting_landings_share_one_check(self):
        foo = self.commit(self.render, "REN-1: x", {"src/main/kotlin/a/Foo.kt": "class Foo // 1\n"})
        more = self.commit(self.render, "REN-2: x", {"src/main/kotlin/a/Foo.kt": "class Foo // 2\n"})
        bar = self.commit(self.audio, "AUD-1: y", {"src/main/kotlin/a/Bar.kt": "class Bar // 1\n"})
        results = self.share((self.render, foo), (self.audio, bar), (self.render, more))
        for (code, out), sha in zip(results, (foo, bar, more)):
            self.assertEqual(0, code, out)
            self.assertIn(f"LANDED: {sha[:9]} is on landing", out)
        self.assertEqual([[self.tip(), "land --tests a.BarTest --tests a.FooTest"]], self.calls())
        # The commit that a later one contains has no merge of its own
        self.assertEqual({("REN-1", "REN-2"), ("AUD-1",)}, {tuple(w["tasks"]) for w in self.status()["landed"][1:]})
        self.assertEqual(3, len(self.status()["landed"]))

    def test_a_red_shared_check_names_the_commit_at_fault_and_lands_the_others(self):
        bad = self.commit(self.render, "REN-1: x", {"src/main/kotlin/a/Foo.kt": "class Foo // BROKEN\n"})
        good = self.commit(self.audio, "AUD-1: y", {"src/main/kotlin/a/Bar.kt": "class Bar // 1\n"})
        (red, why), (green, out) = self.share((self.render, bad), (self.audio, good))
        self.assertEqual((1, 0), (red, green), why + out)
        self.assertIn("FAILED a.FooTest > works()", why)
        self.assertIn("NOT LANDED", why)
        self.assertNotIn("NOT LANDED", out)
        self.assertEqual(3, len(self.calls()))
        self.assertEqual("class Bar // 1", self.on_landing("src/main/kotlin/a/Bar.kt"))
        self.assertNotIn("BROKEN", self.on_landing("src/main/kotlin/a/Foo.kt"))

    def test_a_commit_that_is_green_without_the_red_one_above_it_lands(self):
        good = self.commit(self.render, "REN-1: x", {"src/main/kotlin/a/Bar.kt": "class Bar // 1\n"})
        bad = self.commit(self.render, "REN-2: x", {"src/main/kotlin/a/Foo.kt": "class Foo // BROKEN\n"})
        self.assertEqual([1, 0], [code for code, _ in self.share((self.render, bad), (self.render, good))])
        self.assertEqual(["REN-1"], self.status()["landed"][-1]["tasks"])

    def test_landings_that_conflict_with_each_other_do_not_share(self):
        one = self.commit(self.render, "REN-1: x", {"src/main/kotlin/a/Foo.kt": "class Foo // BROKEN\n"})
        two = self.commit(self.audio, "AUD-1: y", {"src/main/kotlin/a/Foo.kt": "class Foo // 2\n"})
        # The first is red, so the second conflicts with nothing on landing
        self.assertEqual([1, 0], [code for code, _ in self.share((self.render, one), (self.audio, two))])
        self.assertEqual("class Foo // 2", self.on_landing("src/main/kotlin/a/Foo.kt"))

    def test_a_task_whose_patch_landed_under_another_hash_is_not_counted_again(self):
        old = self.commit(self.render, "REN-1: x", {"src/main/kotlin/a/Foo.kt": "class Foo // 1\n"})
        self.commit(self.audio, "AUD-1: y", {"src/main/kotlin/a/Bar.kt": "class Bar // 1\n"})
        self.git(self.audio, "cherry-pick", old)
        self.assertEqual(0, self.land(self.audio, "HEAD").returncode)
        new = self.commit(self.render, "REN-2: x", {"docs/testing/REN-2.md": "look\n"})
        self.assertEqual(0, self.land(self.render, new).returncode)
        self.assertEqual((["REN-2"], ["REN-2: x"]), tuple(self.status()["landed"][-1][k] for k in ("tasks", "subjects")))

    def test_a_slow_test_that_only_mentions_the_change_runs_once(self):
        self.commit(self.render, "REN-1: x", {".gitignore": "build/\n", "src/test/kotlin/a/AppTest.kt":
                                              "package a\n\nclass AppTest {\n    @Test\n    fun works() = Foo()\n}\n"})
        self.assertEqual(0, self.land(self.render, "HEAD").returncode)
        self.env["TOOK"] = "AppTest FooTest"
        for n in (1, 2):
            self.commit(self.render, f"REN-2: {n}", {"src/main/kotlin/a/Foo.kt": f"package a\n\nclass Foo // {n}\n"})
            self.assertEqual(0, self.land(self.render, "HEAD").returncode)
        self.assertEqual(["land --tests a.FooTest --tests a.AppTest", "land --tests a.FooTest"], [c for _, c in self.calls()[-2:]])

    def test_a_changed_member_runs_its_tests_although_its_class_is_a_common_name(self):
        app = "package a\n\nclass App : Controls {\n    override fun delete(\n        path: String,\n    ) {\n        now(%s)\n    }\n\n" \
              "    fun move() = 1\n\n    fun open() = 2\n\n    private fun now(n: Int) = %s\n}\n"
        test = "package a\n\nclass %s {\n    @Test\n    fun works() = %s\n}\n"
        files = {f"src/test/kotlin/a/Common{n}Test.kt": test % (f"Common{n}Test", "App().open()") for n in range(9)}
        files |= {f"src/test/kotlin/a/{name}Test.kt": test % (f"{name}Test", body) for name, body in (
            ("Deletes", "views(App()).delete()"), ("Moves", "views(App()).move()"), ("Unrelated", "Bar().delete()"))}
        self.commit(self.render, "REN-1: x", {"src/main/kotlin/a/App.kt": app % (1, 1), **files})
        self.assertEqual(0, self.land(self.render, "HEAD").returncode)
        for n, change in enumerate(((2, 1), (2, 2)), 2):  # the function itself, then the private one it calls
            self.commit(self.render, f"REN-{n}: x", {"src/main/kotlin/a/App.kt": app % change})
            self.assertEqual(0, self.land(self.render, "HEAD").returncode)
            self.assertEqual("land --tests a.DeletesTest", self.calls()[-1][1])

    def test_a_changed_member_with_a_common_name_runs_the_tests_that_call_it_on_its_class(self):
        app = "package a\n\nclass App {\n    fun update() = %d\n}\n"
        test = "package a\n\nclass %s {\n    @Test\n    fun works() = %s\n}\n"
        files = {f"src/test/kotlin/a/{name}Test.kt": test % (f"{name}Test", body) for name, body in (
            *((f"Common{n}", "App(); update()") for n in range(9)), *((f"Other{n}", "Bar().update()") for n in range(9)),
            ("Calls", "App().update()"))}
        self.commit(self.render, "REN-1: x", {"src/main/kotlin/a/App.kt": app % 1, **files})
        self.assertEqual(0, self.land(self.render, "HEAD").returncode)
        self.commit(self.render, "REN-2: x", {"src/main/kotlin/a/App.kt": app % 2})
        self.assertEqual(0, self.land(self.render, "HEAD").returncode)
        self.assertEqual("land --tests a.CallsTest", self.calls()[-1][1])

    def test_a_changed_source_runs_the_tests_that_read_it_or_its_folder_as_text(self):
        folder = "src/main/kotlin/com/pafoid/skate/editor/imgui/components"
        test = 'package a\n\nclass %s {\n    private val source = File("%s")\n\n    @Test\n    fun works() = 1\n}\n'
        self.commit(self.render, "REN-1: x", {f"{folder}/Old.kt": "// 1\n", **{f"src/test/kotlin/a/{n}.kt": test % (n, path) for n, path in (
            ("InspectorDispatchTest", folder), ("OldTextTest", f"{folder}/Old.kt"), ("BesideTest", f"{folder}/Ol"))}})
        self.assertEqual(0, self.land(self.render, "HEAD").returncode)
        for file, ran in ((f"{folder}/New.kt", ["InspectorDispatchTest"]), (f"{folder}/Old.kt", ["InspectorDispatchTest", "OldTextTest"]),
                          (f"{folder}Else/New.kt", [])):
            self.commit(self.render, "REN-2: x", {file: "// 2\n"})
            self.assertEqual(0, self.land(self.render, "HEAD").returncode)
            self.assertEqual(["land", *(f"a.{n}" for n in ran)], sorted(self.calls()[-1][1].split(" --tests "), key=lambda w: (w != "land", w)))

    def test_a_changed_template_script_runs_the_tests_that_play_its_template_before_the_rest(self):
        templates, tests = "src/main/kotlin/com/pafoid/skate/templates", "src/test/kotlin/com/pafoid/skate/templates"
        script, hud = "src/main/resources/templates/fps/arena.kts", "src/main/resources/templates/fps/hud.kts"
        test = "package t\n\nclass %s {\n    @Test\n    fun works() = %s\n}\n"
        self.commit(self.render, "REN-1: x", {
            script: "1\n", hud: "1\n", f"{templates}/FpsArenaTemplate.kt": 'object FpsArenaTemplate {\n    val s = "/templates/fps/arena.kts"\n'
                                                                            "    val hud = ArenaHud\n}\n",
            f"{templates}/ArenaHud.kt": 'internal object ArenaHud {\n    val s = "/templates/fps/hud.kts"\n}\n',
            f"{tests}/ArenaRig.kt": "package t\n\nclass ArenaRig {\n    val t = FpsArenaTemplate\n}\n",
            f"{tests}/FpsArenaPlayTest.kt": test % ("FpsArenaPlayTest", "open(FpsArenaTemplate)"),
            f"{tests}/RigTest.kt": test % ("RigTest", "ArenaRig()"),
            **{f"src/test/kotlin/a/Near{n}Test.kt": test % (f"Near{n}Test", "FpsArenaTemplate") for n in range(9)},
            **{f"src/test/kotlin/a/Rare{n}Test.kt": test % (f"Rare{n}Test", f"rare{n}()") for n in range(45)}})
        self.assertEqual(0, self.land(self.render, "HEAD").returncode)
        rare = {"src/main/kotlin/a/Rare.kt": "package a\n\n" + "".join(f"fun rare{n}() = 1\n" for n in range(45))}
        play = "land --tests t.FpsArenaPlayTest --tests t.RigTest"
        near = "".join(f" --tests t.Near{n}Test" for n in range(9))
        for files, chosen in (({script: "2\n"}, play + near), ({hud: "2\n"}, play + near), ({script: "3\n", **rare}, play + near + " --tests t.Rare")):
            self.commit(self.render, "REN-2: x", files)
            self.assertEqual(0, self.land(self.render, "HEAD").returncode)
            self.assertTrue(self.calls()[-1][1].startswith(chosen), self.calls()[-1][1])
        many = {f"src/test/kotlin/a/Far{n}Test.kt": test % (f"Far{n}Test", "FpsArenaTemplate") for n in range(10)}
        self.commit(self.render, "REN-3: x", many)
        self.assertEqual(0, self.land(self.render, "HEAD").returncode)
        self.commit(self.render, "REN-4: x", {script: "4\n"})
        self.assertEqual(0, self.land(self.render, "HEAD").returncode)
        self.assertEqual(play, self.calls()[-1][1])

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
        self.assertEqual([revert, "land --tests a.FooTest"], self.calls()[-1])
        r = self.land(self.render, first)
        self.assertEqual(2, r.returncode)
        self.assertIn(f"git revert {revert[:9]}", r.stdout)
        # As that message says
        self.git(self.render, "merge", "-q", "landing")
        self.git(self.render, "revert", "--no-edit", revert)
        self.assertEqual(0, self.land(self.render, "HEAD").returncode)
        self.assertEqual("class Foo // 1", self.on_landing("src/main/kotlin/a/Foo.kt"))

    def from_an_older_tree(self):
        """SMP-83 (commit 45a56085d on 2a503ab2c): audio's work lands and the lead's tracker commits come with it, then render
        squashes its work onto landing with the tree it had before. (The merge of audio's landing, render's commit.)"""
        self.commit(self.main, "chore(backlog): X-1 done, X-2 filed", {".issues/X-1.md": "done\n", ".issues/X-2.md": "todo\n"})
        fix = self.commit(self.audio, "AUD-1: the fix", {"src/main/kotlin/a/Bar.kt": "class Bar // 1\n",
                                                         "src/test/kotlin/a/NewTest.kt": "class NewTest\n"})
        self.assertEqual(0, self.land(self.audio, fix).returncode)
        self.commit(self.render, "wip", {"src/main/kotlin/a/Foo.kt": "class Foo // 1\n"})
        self.git(self.render, "reset", "-q", "--soft", "landing")
        self.git(self.render, "commit", "-qm", "REN-1: x")
        return self.tip(), self.git(self.render, "rev-parse", "HEAD")

    def test_a_commit_made_from_an_older_tree_is_refused_and_names_what_it_undoes(self):
        merge, work = self.from_an_older_tree()
        before = len(self.calls())
        for options in ((), ("--fix",), ("--undo", merge)):  # the tracker is refused whatever the options
            r = self.land(self.render, work, *options)
            self.assertEqual((1, merge, before), (r.returncode, self.tip(), len(self.calls())), r.stdout)
            self.assertIn("only the lead does, on master:\n  .issues/X-1.md\n  .issues/X-2.md\n", r.stdout)
            self.assertEqual("--undo" not in options, f"before {merge[:9]} (Land AUD-1 from agents/audio):\n"
                             "  src/main/kotlin/a/Bar.kt\n  src/test/kotlin/a/NewTest.kt\n" in r.stdout, r.stdout)
            self.assertNotIn("Foo.kt", r.stdout)
        # As the message says
        self.git(self.render, "checkout", "landing", "--", ".issues", "src/main/kotlin/a/Bar.kt", "src/test/kotlin/a/NewTest.kt")
        self.git(self.render, "commit", "-qm", "REN-1: others' work back")
        r = self.land(self.render, "HEAD")
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertEqual(("class Foo // 1", "class Bar // 1", "done"), tuple(
            self.on_landing(p) for p in ("src/main/kotlin/a/Foo.kt", "src/main/kotlin/a/Bar.kt", ".issues/X-1.md")))

    def test_work_undone_on_purpose_lands_with_the_command_the_refusal_prints(self):
        self.assertEqual(0, self.land(self.audio, self.commit(self.audio, "AUD-1: y", {"src/main/kotlin/a/Bar.kt": "class Bar // 1\n"})).returncode)
        merge = self.tip()
        self.assertEqual(0, self.land(self.audio, self.commit(self.audio, "AUD-2: y", {"docs/x.md": "x\n"})).returncode)
        self.git(self.render, "merge", "-q", "landing")
        back = self.commit(self.render, "REN-1: as it was", {"src/main/kotlin/a/Bar.kt": "package a\n\nclass Bar\n"})
        r = self.land(self.render, back)
        self.assertEqual(1, r.returncode)
        self.assertIn(f"land.sh {back[:9]} --undo {merge[:9]}\n", r.stdout)
        self.assertEqual(2, self.land(self.render, back, "--undo", "nothing").returncode)
        r = self.land(self.render, back, "--undo", merge[:9])
        self.assertEqual(0, r.returncode, r.stdout)

    def test_a_git_revert_and_a_moved_file_are_no_undone_work(self):
        text = "".join(f"line {n}\n" for n in range(20))
        first = self.commit(self.audio, "AUD-1: y", {"src/main/kotlin/a/Bar.kt": "class Bar // 1\n", "docs/new.md": text})
        self.assertEqual(0, self.land(self.audio, first).returncode)
        self.git(self.render, "merge", "-q", "landing")
        self.git(self.render, "mv", "docs/new.md", "docs/moved.md")
        self.commit(self.render, "REN-1: moved", {"docs/moved.md": text + "more\n"})
        self.assertEqual(0, self.land(self.render, "HEAD").returncode)
        self.git(self.audio, "merge", "-q", "landing")
        self.commit(self.audio, "AUD-2: y", {"docs/moved.md": text})
        self.git(self.audio, "revert", "--no-edit", "HEAD")
        self.commit(self.audio, "AUD-3: y", {"src/main/kotlin/a/Bar.kt": "class Bar // 2\n"})
        self.assertEqual(0, self.land(self.audio, "HEAD").returncode)
        self.git(self.audio, "revert", "--no-edit", "HEAD")
        r = self.land(self.audio, "HEAD")
        self.assertEqual(0, r.returncode, r.stdout)

    def quick(self, name, package="com.pafoid.skate.cli"):
        return {f"src/test/kotlin/q/{name}.kt": f"package {package}\n\nclass {name} {{\n    @Test\n    fun works() = 1\n}}\n"}

    def test_every_landing_runs_the_quick_tests_of_generated_files_and_tables(self):
        self.commit(self.render, "REN-1: base", {**self.quick("CliDocsTest"), **self.quick("StringTablesTest", "a")})
        self.assertEqual(0, self.land(self.render, "HEAD").returncode)
        # Nothing tells that this file is a source of docs/cli.md, which its landing leaves stale
        r = self.land(self.render, self.commit(self.render, "REN-2: x", {"ops/a.txt": "new\n"}))
        self.assertEqual(0, r.returncode, r.stdout + r.stderr)
        self.assertEqual("land --tests com.pafoid.skate.cli.CliDocsTest --tests a.StringTablesTest", self.calls()[-1][1])
        self.assertEqual("new", self.on_landing("docs/cli.md"))

    def test_the_budget_leaves_out_the_tests_that_take_long_not_the_quick_ones_after_them(self):
        test = "package a\n\nclass %s {\n    @Test\n    fun works() = %s\n}\n"
        names = [f"Long{n}Test" for n in range(6)] + [f"Quick{n}Test" for n in range(50)]
        self.commit(self.render, "REN-1: x", {f"src/test/kotlin/a/{n}.kt": test % (n, f"rare{i:02}()") for i, n in enumerate(names)})
        self.assertEqual(0, self.land(self.render, "HEAD").returncode)
        state = next((self.tmp / "state").iterdir())
        (state / "times.json").write_text(json.dumps({f"a.{n}": 50 if n.startswith("Long") else 0.1 for n in names}))
        self.commit(self.render, "REN-2: x", {"src/main/kotlin/a/Rare.kt": "package a\n\n" + "".join(f"fun rare{i:02}() = 1\n" for i in range(56))})
        r = self.land(self.render, "HEAD")
        self.assertIn("3 more test file(s) left to CI", r.stdout)
        ran = self.calls()[-1][1]
        self.assertEqual((3, 50), (ran.count("a.Long"), ran.count("a.Quick")))

    def test_a_changed_clip_plays_the_scenarios_however_long_they_take(self):
        clip = "assets/Animations/jump.skanim"
        self.commit(self.render, "REN-1: x", {".gitignore": "build/\n", clip: "1\n", **self.quick("SkateScenariosTest", "a")})
        self.env["TOOK"] = "SkateScenariosTest"
        for files, ran in (({clip: "2\n"}, True), ({clip: "3\n"}, True), ({"src/main/kotlin/a/Baz.kt": "package a\n\nclass Baz\n"}, False)):
            self.commit(self.render, "REN-2: x", files)
            self.assertEqual(0, self.land(self.render, "HEAD").returncode)
            self.assertEqual("land --tests a.SkateScenariosTest" if ran else "land", self.calls()[-1][1])

    def test_generated_docs_are_regenerated_not_merged(self):
        self.commit(self.render, "REN-0: x", self.quick("CliDocsTest"))
        self.assertEqual(0, self.land(self.render, "HEAD").returncode)
        self.git(self.audio, "merge", "-q", "landing")
        first = self.commit(self.render, "REN-1: x", {"ops/b.txt": "render\n", "docs/cli.md": "base\nrender\n"})
        second = self.commit(self.audio, "AUD-1: y", {"ops/c.txt": "audio\n", "docs/cli.md": "base\naudio\n"})
        self.assertEqual(0, self.land(self.render, first).returncode)
        old = self.tip()
        r = self.land(self.audio, second)
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertEqual("base\nrender\naudio", self.on_landing("docs/cli.md"))
        self.assertEqual([old, second], self.git(self.main, "rev-parse", "landing^@").split())
        self.assertEqual("land --tests com.pafoid.skate.cli.CliDocsTest", self.calls()[-1][1])
        # Stale without a conflict: the check finds it, and its own second run passes
        third = self.commit(self.render, "REN-2: z", {"ops/d.txt": "more\n", "docs/cli.md": "new\nbase\nrender\n"})
        r = self.land(self.render, third)
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertEqual("base\nrender\naudio\nmore", self.on_landing("docs/cli.md"))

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


class ReplayTest(unittest.TestCase):
    """TLG-203: what turned batches 101 and 102 red, on this repository's own files."""
    FILES = subprocess.run(["git", "ls-files", "--full-name", ":/"], cwd=HERE, capture_output=True, text=True, check=True).stdout.splitlines()
    TESTS = [p for p in FILES if "/src/test/" in f"/{p}" and p.endswith("Test.kt")]
    RUNTIME = "engine-runtime/src/main/kotlin/com/pafoid/skate/engine"

    def test_a_changed_file_selects_the_test_or_scenario_that_was_red(self):
        for changed, red in (
                ("assets/Data/strings/game/hud.properties", "StringTablesTest"),
                (f"{self.RUNTIME}/gameplay/skate/player/SkateStep.kt", "SkateComboBehaviorTest"),
                ("assets/Animations/Parkour/Mixamo/parkour_vault.skanim", "ParkourClimbPoseTest"),
                ("assets/Sounds/Music/neon_arcade_nights.ogg", "DesktopDecodersTest"),
                (f"{self.RUNTIME}/assets/prefab/PrefabCatalog.kt", "McpDocsTest"),
                ("assets/Models/jimbo.glb", "AppearanceTattoosTest"),
                ("assets/Animations/skater.controller.json", "MixamoParkourClipsTest"),
                ("assets/Animations/Parkour/Mixamo/parkour_push_off_left.skanim", "SkateScenariosTest"),
                (f"{self.RUNTIME}/ecs/systems/LocomotionSystem.kt", "SkateScenariosTest")):
            with self.subTest(changed=changed):
                self.assertIn(changed, self.FILES)
                chosen = land.always([changed], self.TESTS) + land.readers([changed], self.TESTS)
                self.assertIn(red, [Path(p).stem for p in chosen])
        self.assertEqual(land.matching(self.TESTS, land.QUICK), land.always(["src/main/kotlin/com/pafoid/skate/editor/ui/Panel.kt"], self.TESTS))

    def test_no_entry_of_the_tables_is_out_of_date(self):
        for pattern in {*land.QUICK, land.SCENARIOS, *(t for _, tests in land.READERS for t in tests)}:
            self.assertTrue(land.matching(self.TESTS, [pattern]), pattern)
        for path in [*(path for path, _ in land.READERS), land.PLAYED_BY_SCENARIOS]:
            for part in path.pattern.split("|"):
                if part.count("(") == part.count(")"):
                    self.assertTrue(any(re.search(part, p) for p in self.FILES), part)


if __name__ == "__main__":
    unittest.main()
