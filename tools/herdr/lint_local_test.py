#!/usr/bin/env python3
"""Offline tests of build.sh lint --local / --fix (TLG-129, TLG-108, TLG-159) against a fake java. Run: tools/herdr/lint-local.test.sh"""
import hashlib
import io
import json
import os
import subprocess
import sys
import tempfile
import textwrap
import unittest
import unittest.mock
from contextlib import redirect_stdout
from pathlib import Path

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent))
import builder  # noqa: E402
import lint_local  # noqa: E402

# Stands in for `java -jar detekt-cli.jar`: logs its arguments, prints a detekt finding line for each planted marker,
# rewrites BAD_FORMAT with --auto-correct, and fails like detekt on a file holding CRASH. Like detekt, it leaves out a
# finding the baseline holds (keyed on the line's text), and corrects that one all the same.
FAKE_JAVA = textwrap.dedent(r'''
    import json, os, sys
    args = sys.argv[1:]
    if args[-1].startswith("@"):  # detekt's argument file, one argument per line
        args[-1:] = open(args[-1][1:]).read().splitlines()
    with open(os.environ["FAKE_JAVA_LOG"], "a") as f:
        f.write(json.dumps(args) + "\n")
    fix = "--auto-correct" in args
    found = 0
    held = open(args[args.index("--baseline") + 1]).read() if "--baseline" in args else ""
    for p in args[args.index("--input") + 1].split(","):
        text = open(p, newline="").read()
        if "CRASH" in text:
            print("Exception in thread \"main\" java.lang.IllegalStateException: parse error", file=sys.stderr)
            sys.exit(1)
        if fix and "BAD_FORMAT" in text:
            open(p, "w", newline="").write(text.replace("BAD_FORMAT", "GOOD_FORMAT"))
        for i, line in enumerate(text.splitlines(), 1):
            for tag, rule in (("BAD_FORMAT", "ImportOrdering"), ("BAD_STYLE", "UnusedPrivateProperty")):
                if tag in line and f"<ID>{rule}:{os.path.basename(p)}${line.strip()}</ID>" not in held:
                    print(f"{p}:{i}:1: planted {tag} [{rule}]")
                    found += 1
    print()
    if found:
        print(f"Analysis failed with {found} weighted issues.")
        sys.exit(2)
''')


def git(cwd: Path, *args: str) -> str:
    return subprocess.run(["git", *args], cwd=cwd, check=True, capture_output=True, text=True).stdout


class LintLocalTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        base = Path(self.tmp.name)
        self.wt = base / "repo"
        self.wt.mkdir()
        self.jars = base / "jars"
        self.jars.mkdir()
        for name, _, _ in lint_local.JARS.values():
            (self.jars / name).write_bytes(b"fake jar")
        fake = base / "fake_java.py"
        fake.write_text(FAKE_JAVA)
        self.log = base / "java.log"
        self.spool = base / "spool"
        self.spool.mkdir()
        self.env = unittest.mock.patch.dict(os.environ, {
            "SKATE_BUILDER_LINT_JAVA": f"{sys.executable} {fake}", "SKATE_BUILDER_DETEKT_DIR": str(self.jars),
            "FAKE_JAVA_LOG": str(self.log), "SKATE_BUILDER_HOME": str(self.spool)})
        self.env.start()
        self.write("config/detekt/detekt.yml", "build:\n  maxIssues: 0\n")
        self.write("detekt-baseline.xml", "<SmellBaseline/>\n")
        self.write("src/main/kotlin/a/Clean.kt", "package a\n")
        self.write("README.md", "readme\n")
        git(self.wt, "init", "-q", "-b", "master")
        git(self.wt, "-c", "user.name=t", "-c", "user.email=t@t", "add", "-A")
        git(self.wt, "-c", "user.name=t", "-c", "user.email=t@t", "commit", "-q", "-m", "init")
        git(self.wt, "checkout", "-q", "-b", "agents/tooling")

    def tearDown(self):
        self.env.stop()
        self.tmp.cleanup()

    def write(self, rel: str, text: str) -> None:
        p = self.wt / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text)

    def commit(self, msg: str = "change") -> None:
        git(self.wt, "add", "-A")
        git(self.wt, "-c", "user.name=t", "-c", "user.email=t@t", "commit", "-q", "-m", msg)

    def calls(self) -> list[list[str]]:
        return [json.loads(ln) for ln in self.log.read_text().splitlines()] if self.log.exists() else []

    def client(self, *argv: str) -> tuple[int, str]:
        lines: list[str] = []
        cwd = os.getcwd()
        os.chdir(self.wt)
        try:
            code = builder.client(list(argv), out=lines.append)
        finally:
            os.chdir(cwd)
        return code, "\n".join(lines)

    # ------------------------------------------------------------------------------------------------- file selection

    def test_module_of_follows_each_projects_detekt_sources(self):
        cases = {
            "src/main/kotlin/a/A.kt": "root", "src/test/kotlin/a/ATest.kt": "root", "src/main/java/a/B.kt": "root",
            "src/main/kotlin/a/script.kts": "root",
            "engine-runtime/src/main/kotlin/x/R.kt": "engine-runtime",
            "engine-desktop/src/test/kotlin/x/D.kt": "engine-desktop",
            "tools/cli/src/main/kotlin/c/C.kt": "tools:cli", "tools/mcp/src/test/kotlin/m/M.kt": "tools:mcp",
            "android/src/androidTest/kotlin/p/P.kt": "android",
            "services/online/src/test/kotlin/o/O.kt": "services:online",  # TLG-140
            # not linted by any detekt task: build scripts, resources, Android's shared test folder, build outputs
            "build.gradle.kts": None, "engine-runtime/build.gradle.kts": None, "src/main/resources/a/R.kt": None,
            "android/src/sharedTest/kotlin/p/S.kt": None, "engine-runtime/build/generated/x/G.kt": None,
            "build/src/main/kotlin/G.kt": None, "src/test/kotlin/p/build/B.kt": "root",
            "src/main/kotlin/a/Notes.md": None, "tools/herdr/builder.py": None,
        }
        for path, module in cases.items():
            self.assertEqual(module, lint_local.module_of(path), path)

    def test_changed_kotlin_takes_commits_working_tree_and_untracked_files_only_kotlin(self):
        self.write("src/main/kotlin/a/Committed.kt", "package a\n")
        self.write("docs/x.md", "doc\n")
        self.commit()
        self.write("src/main/kotlin/a/Clean.kt", "package a\n// edited\n")    # working tree only
        self.write("engine-runtime/src/main/kotlin/r/New.kt", "package r\n")  # untracked
        mb, files = lint_local.changed_kotlin(self.wt, "master")
        self.assertEqual(git(self.wt, "rev-parse", "master").strip(), mb)
        self.assertEqual(sorted(["src/main/kotlin/a/Committed.kt", "src/main/kotlin/a/Clean.kt",
                                 "engine-runtime/src/main/kotlin/r/New.kt"]), sorted(files))

    def test_changed_kotlin_without_merge_base_raises(self):
        with self.assertRaises(ValueError):
            lint_local.changed_kotlin(self.wt, "no-such-branch")

    def test_select_files_groups_by_module_and_filters(self):
        self.write("engine-runtime/src/main/kotlin/r/R.kt", "package r\n")
        changed = ["src/main/kotlin/a/Clean.kt", "engine-runtime/src/main/kotlin/r/R.kt", "build.gradle.kts",
                   "src/main/kotlin/a/Deleted.kt"]
        groups, refusals = lint_local.select_files(self.wt, changed, [], "", False)
        self.assertEqual({"root": ["src/main/kotlin/a/Clean.kt"],
                          "engine-runtime": ["engine-runtime/src/main/kotlin/r/R.kt"]}, groups)
        self.assertEqual([], refusals)
        groups, _ = lint_local.select_files(self.wt, changed, [], "engine-runtime", False)
        self.assertEqual(["engine-runtime"], list(groups))

    def test_select_files_refuses_named_files_outside_the_detekt_sources(self):
        _, refusals = lint_local.select_files(self.wt, [], ["build.gradle.kts", "src/main/kotlin/a/Missing.kt"], "",
                                              False)
        self.assertEqual(2, len(refusals))
        groups, refusals = lint_local.select_files(self.wt, [], [str(self.wt / "src/main/kotlin/a/Clean.kt")], "",
                                                   False)
        self.assertEqual({"root": ["src/main/kotlin/a/Clean.kt"]}, groups)

    def test_select_files_all_takes_every_source_file_of_the_module(self):
        self.write("src/test/kotlin/a/CleanTest.kt", "package a\n")
        self.write("src/main/resources/x/Skip.kt", "x\n")
        self.write("engine-runtime/src/main/kotlin/r/R.kt", "package r\n")
        groups, _ = lint_local.select_files(self.wt, [], [], "root", True)
        self.assertEqual({"root": ["src/main/kotlin/a/Clean.kt", "src/test/kotlin/a/CleanTest.kt"]}, groups)

    # ------------------------------------------------------------------------------------------------------ the runs

    def test_local_runs_one_detekt_per_module_with_its_baseline_and_the_repo_config(self):
        self.write("src/main/kotlin/a/Bad.kt", "package a\nval x = BAD_STYLE\n")
        self.write("engine-runtime/detekt-baseline.xml", "<SmellBaseline/>\n")
        self.write("engine-runtime/src/main/kotlin/r/R.kt", "package r\nimport BAD_FORMAT\n")
        code, out = self.client("lint", "--local")
        self.assertEqual(builder.EXIT_FAILED, code, out)
        self.assertIn("src/main/kotlin/a/Bad.kt:2:1: planted BAD_STYLE [UnusedPrivateProperty]", out)
        self.assertIn("engine-runtime/src/main/kotlin/r/R.kt:2:1: planted BAD_FORMAT [ImportOrdering]", out)
        self.assertNotIn(str(self.wt) + "/", out.replace(str(self.jars), ""), "finding paths are worktree-relative")
        self.assertIn("2 finding(s) in 2 file(s)", out)
        self.assertIn("stays the DONE gate", out)
        by_module = {Path(c[c.index("--baseline") + 1]).parent.name: c for c in self.calls()}
        self.assertEqual({"repo", "engine-runtime"}, set(by_module))
        root = by_module["repo"]
        self.assertEqual(["-jar", str(self.jars / lint_local.JARS["cli"][0])], root[:2])
        self.assertEqual(str(self.wt / "config/detekt/detekt.yml"), root[root.index("--config") + 1])
        self.assertEqual(str(self.jars / lint_local.JARS["formatting"][0]), root[root.index("--plugins") + 1])
        self.assertEqual("17", root[root.index("--jvm-target") + 1])
        self.assertIn("--build-upon-default-config", root)
        self.assertNotIn("--auto-correct", root)
        self.assertEqual(str(self.wt / "src/main/kotlin/a/Bad.kt"), root[root.index("--input") + 1])

    def test_local_without_findings_passes_and_skips_a_module_without_baseline_flag(self):
        self.write("tools/cli/src/main/kotlin/c/C.kt", "package c\n")
        code, out = self.client("lint", "--local", "--module", "tools:cli")
        self.assertEqual(builder.EXIT_OK, code, out)
        self.assertIn("no finding", out)
        (call,) = self.calls()
        self.assertNotIn("--baseline", call)  # tools/cli has no detekt-baseline.xml in this repo

    def test_local_with_nothing_changed_runs_no_detekt(self):
        code, out = self.client("lint", "--local")
        self.assertEqual(builder.EXIT_OK, code, out)
        self.assertIn("nothing to lint", out)
        self.assertEqual([], self.calls())

    def test_named_files_and_base(self):
        self.write("src/main/kotlin/a/Bad.kt", "val x = BAD_STYLE\n")
        self.commit()
        code, out = self.client("lint", "--local", "--base", "HEAD")  # nothing changed since HEAD
        self.assertEqual(builder.EXIT_OK, code, out)
        code, out = self.client("lint", "--local", "src/main/kotlin/a/Bad.kt")
        self.assertEqual(builder.EXIT_FAILED, code, out)

    def test_detekt_failure_on_a_file_is_a_failure_with_its_error(self):
        self.write("src/main/kotlin/a/Broken.kt", "CRASH\n")
        code, out = self.client("lint", "--local")
        self.assertEqual(builder.EXIT_FAILED, code, out)
        self.assertIn("detekt failed in root (exit 1)", out)
        self.assertIn("parse error", out)

    def test_fix_autocorrects_then_reports_what_is_left(self):
        self.write("src/main/kotlin/a/Fmt.kt", "package a\r\nimport BAD_FORMAT\r\nval y = BAD_STYLE\r\n")
        self.write("src/main/kotlin/a/Only.kt", "package a\nval z = BAD_STYLE\n")
        code, out = self.client("lint", "--fix")
        self.assertEqual(builder.EXIT_FAILED, code, out)  # BAD_STYLE has no autocorrect
        self.assertIn("fixed: src/main/kotlin/a/Fmt.kt", out)
        self.assertNotIn("fixed: src/main/kotlin/a/Only.kt", out)
        self.assertNotIn("BAD_FORMAT", out)
        self.assertIn("fixed 1 file(s); 2 finding(s) in 2 file(s) left", out)
        self.assertEqual(b"package a\r\nimport GOOD_FORMAT\r\nval y = BAD_STYLE\r\n",
                         (self.wt / "src/main/kotlin/a/Fmt.kt").read_bytes())
        fix_pass, report_pass = self.calls()
        self.assertIn("--auto-correct", fix_pass)
        config, overlay = fix_pass[fix_pass.index("--config") + 1].split(",")
        self.assertEqual(str(self.wt / "config/detekt/detekt.yml"), config)
        self.assertFalse(Path(overlay).exists(), "the overlay is removed after the run")
        self.assertNotIn("--auto-correct", report_pass)
        self.assertEqual(config, report_pass[report_pass.index("--config") + 1])

    # ------------------------------------------------------------------------------------------- CPU of a run (TLG-169)

    def inputs(self) -> list[list[str]]:
        """The file names each detekt run was given."""
        return [[Path(p).name for p in c[c.index("--input") + 1].split(",")] for c in self.calls()]

    def test_a_file_is_linted_again_only_when_it_changed_and_its_findings_still_fail(self):
        self.write("src/main/kotlin/a/Bad.kt", "package a\nval x = BAD_STYLE\n")
        self.write("src/main/kotlin/a/Ok.kt", "package a\n")
        first_code, first = self.client("lint", "--local")
        code, out = self.client("lint", "--local")
        self.assertEqual((builder.EXIT_FAILED, builder.EXIT_FAILED), (first_code, code))
        found = [ln for ln in first.splitlines() if "planted" in ln]
        self.assertEqual(1, len(found))
        self.assertEqual(found, [ln for ln in out.splitlines() if "planted" in ln])
        self.assertIn("2 file(s) unchanged since an earlier lint", out)
        self.assertEqual([["Bad.kt", "Ok.kt"]], self.inputs())
        self.write("src/main/kotlin/a/Ok.kt", "package a\nval y = BAD_STYLE\n")
        code, out = self.client("lint", "--local")
        self.assertIn("2 finding(s) in 2 file(s)", out)
        self.assertEqual(["Ok.kt"], self.inputs()[-1])

    def test_a_changed_config_or_baseline_lints_every_file_again(self):
        self.write("src/main/kotlin/a/Bad.kt", "package a\nval x = BAD_STYLE\n")
        self.client("lint", "--local")
        self.write("detekt-baseline.xml", self.baseline("UnusedPrivateProperty:Bad.kt$val x = BAD_STYLE"))
        self.assertEqual(builder.EXIT_OK, self.client("lint", "--local")[0])
        self.write("config/detekt/detekt.yml", "build:\n  maxIssues: 1\n")
        self.client("lint", "--local")
        self.assertEqual(3, len(self.calls()))

    def test_a_run_that_failed_on_a_file_is_not_kept(self):
        self.write("src/main/kotlin/a/Broken.kt", "CRASH\n")
        for _ in range(2):
            code, out = self.client("lint", "--local")
            self.assertEqual(builder.EXIT_FAILED, code, out)
            self.assertIn("detekt failed in root", out)
        self.assertEqual(2, len(self.calls()))

    def test_a_file_edited_during_the_run_is_not_kept(self):
        self.write("src/main/kotlin/a/Bad.kt", "package a\nval x = BAD_STYLE\n")
        real = lint_local.run_detekt

        def edit_after(*args, **kwargs):
            result = real(*args, **kwargs)
            self.write("src/main/kotlin/a/Bad.kt", "package a\n")
            return result
        with unittest.mock.patch.object(lint_local, "run_detekt", edit_after):
            self.client("lint", "--local")
        self.assertEqual([], list((self.spool / "lint-cache").glob("*")))
        self.assertEqual(builder.EXIT_OK, self.client("lint", "--local")[0])

    def test_fix_again_runs_nothing_and_still_lists_the_dropped_corrections(self):
        self.on_master({"src/main/kotlin/a/Old.kt": "package a\nimport BAD_FORMAT\nval a = 1\nval b = 2\nval c = 3\n"})
        self.write("src/main/kotlin/a/Old.kt", "package a\nimport BAD_FORMAT\nval a = 1\nval b = 2\nval c = 4\n")
        first = self.client("lint", "--fix")
        self.assertIn("dropped: src/main/kotlin/a/Old.kt: 1 correction(s)", first[1])
        calls = len(self.calls())
        again = self.client("lint", "--fix")
        self.assertEqual(calls, len(self.calls()))
        self.assertEqual(first[0], again[0])
        self.assertEqual(first[1].splitlines()[1:-1], again[1].splitlines()[1:-1])

    def test_old_cache_entries_are_deleted(self):
        cache = lint_local.Cache(self.spool / "lint-cache", self.wt)
        cache.put({"old": b"", "used": b"x"})
        for name in ("old", "used"):
            os.utime(cache.folder / name, (0, 0))
        self.assertEqual(b"x", cache.get("used"))
        cache.put({"new": b""})
        self.assertEqual({"used", "new"}, {p.name for p in cache.folder.iterdir()})

    def test_a_file_list_above_the_systems_argument_limit_is_linted_in_one_run(self):
        folder = "src/main/kotlin/" + "/".join(["long" * 40] * 3)
        files = [f"{folder}/File{i}.kt" for i in range(300)]
        for f in files:
            self.write(f, "package a\n")
        self.write(files[-1], "package a\nval x = BAD_STYLE\n")
        joined = ",".join(str(self.wt / f) for f in files)
        with self.assertRaises(OSError):  # what the list was before: one argument above the limit
            subprocess.run(["true", joined])
        code, out = self.client("lint", "--local", "--all", "--module", "root")
        self.assertEqual(builder.EXIT_FAILED, code, out)
        self.assertIn(f"{files[-1]}:2:1: planted BAD_STYLE [UnusedPrivateProperty]", out)
        self.assertIn("1 finding(s) in 1 file(s)", out)
        (given,) = self.inputs()
        self.assertEqual(301, len(given))

    def test_the_first_run_writes_the_class_archive_and_later_ones_use_it(self):
        java = Path(self.tmp.name) / "jdk/bin/java"
        lib = Path(self.tmp.name) / "jdk/lib/server/libjvm.so"
        for p in (java, lib):
            p.parent.mkdir(parents=True)
            p.write_text("x")
        java.chmod(0o755)
        with unittest.mock.patch.dict(os.environ):
            del os.environ["SKATE_BUILDER_LINT_JAVA"]
            flags = lint_local.jvm_flags([str(java)], self.jars, 1)
            self.assertIn("-XX:TieredStopAtLevel=1", flags)
            (written,) = [f.split("=", 1)[1] for f in flags if f.startswith("-XX:ArchiveClassesAtExit=")]
            (self.jars / "classes-other.jsa").write_text("another JVM's")
            lint_local.keep_archive(flags)  # the run wrote none: nothing changes
            self.assertTrue((self.jars / "classes-other.jsa").exists())
            Path(written).write_text("archive")
            lint_local.keep_archive(flags)
            (archive,) = self.jars.glob("classes-*")
            many = lint_local.jvm_flags([str(java)], self.jars, lint_local.C1_MAX_FILES + 1)
            self.assertIn(f"-XX:SharedArchiveFile={archive}", many)
            self.assertNotIn("-XX:TieredStopAtLevel=1", many)
            lib.write_text("an updated JVM")
            self.assertFalse(any("SharedArchiveFile" in f for f in lint_local.jvm_flags([str(java)], self.jars, 1)))
        self.assertEqual([], lint_local.jvm_flags([str(java)], self.jars, 1), "a java of the caller's runs as given")

    # ----------------------------------------------------------------------------------------- revived findings (TLG-159)

    def on_master(self, files: dict[str, str]) -> None:
        """Commits [files] on master and starts the branch from there."""
        git(self.wt, "checkout", "-q", "master")
        for rel, text in files.items():
            self.write(rel, text)
        self.commit("base")
        git(self.wt, "checkout", "-q", "-B", "agents/tooling")

    @staticmethod
    def baseline(*ids: str) -> str:
        return ("<SmellBaseline>\n  <CurrentIssues>\n" + "".join(f"    <ID>{i}</ID>\n" for i in ids)
                + "  </CurrentIssues>\n</SmellBaseline>\n")

    def marks(self, file: str, *findings: tuple[int, str]) -> list[bool]:
        return lint_local.revived(self.wt, git(self.wt, "rev-parse", "master").strip(),
                                  [(file, line, rule) for line, rule in findings])

    def test_a_revived_finding_is_marked_and_a_new_one_is_not_and_both_fail(self):
        self.on_master({
            "src/main/kotlin/a/Old.kt": "package a\nval a = BAD_STYLE\nval b = BAD_STYLE\n",
            "detekt-baseline.xml": self.baseline("UnusedPrivateProperty:Old.kt$val a = BAD_STYLE",
                                                 "UnusedPrivateProperty:Old.kt$val b = BAD_STYLE")})
        self.write("src/main/kotlin/a/Old.kt", "package a\nval renamed = BAD_STYLE\nval b = BAD_STYLE\n")
        code, out = self.client("lint", "--local")
        self.assertEqual(builder.EXIT_FAILED, code, "a revived finding still fails\n" + out)
        self.assertIn("Old.kt:2:1: planted BAD_STYLE [UnusedPrivateProperty] (revived)", out)
        self.assertNotIn("Old.kt:3:1", out)
        self.assertIn("1 finding(s) in 1 file(s)", out)
        self.assertIn("It still fails: fix it", out)

        # the same rule in the same file, but every baselined line is still there
        self.write("src/main/kotlin/a/Old.kt",
                   "package a\nval a = BAD_STYLE\nval b = BAD_STYLE\nval added = BAD_STYLE\n")
        code, out = self.client("lint", "--local", "src/main/kotlin/a/Old.kt")
        self.assertEqual(builder.EXIT_FAILED, code, out)
        self.assertIn("Old.kt:4:1: planted BAD_STYLE [UnusedPrivateProperty]", out)
        self.assertNotIn("(revived)", out)

    def test_revived_by_a_signature_an_import_or_a_class_rename(self):
        file = "src/main/kotlin/a/Player.kt"
        base = ("package a\n\nimport b.B\nimport a.A\n\nclass Player {\n    fun run(\n        x: List<Int>,\n    ): Int {\n"
                "        return 1\n    }\n    fun stop() {}\n}\n")
        self.on_master({file: base, "detekt-baseline.xml": self.baseline(
            "ReturnCount:Player.kt$Player$fun run( x: List&lt;Int&gt;, ): Int", "ImportOrdering:Player.kt$import b.B import a.A",
            "TooManyFunctions:Player.kt$Player", "Filename:Player.kt$a.Player.kt", "NoConsecutiveBlankLines:Player.kt$Player$ ")})
        found = [(7, "ReturnCount"), (3, "ImportOrdering"), (6, "TooManyFunctions"), (1, "Filename"),
                 (9, "NoConsecutiveBlankLines"), (7, "LongMethod")]
        cases = {
            "nothing keyed on": (base.replace("stop() {}", "stop() { x() }"), []),
            "a parameter": (base.replace("List<Int>,", "List<Int>, y: Int,"), ["ReturnCount"]),
            "an import": (base.replace("import a.A\n", "import a.A\nimport a.C\n"), []),
            "an import in between": (base.replace("import a.A\n", "import a.C\nimport a.A\n"), ["ImportOrdering"]),
            "the class name": (base.replace("class Player ", "class PlayerBody "),
                               ["ReturnCount", "TooManyFunctions", "NoConsecutiveBlankLines"]),
            "the package": (base.replace("package a", "package c"), ["Filename"]),
        }
        for name, (text, rules) in cases.items():
            self.write(file, text)
            self.assertEqual(rules, [r for (_, r), m in zip(found, self.marks(file, *found)) if m], name)

    def test_a_long_line_revived_by_a_deleted_comment_is_marked(self):
        # detekt keys a long line under a comment on its first word (`Foo$val`), and on its text without the comment
        file = "src/main/kotlin/a/Foo.kt"
        self.on_master({file: "class Foo {\n    // why\n    val long = 1\n    val other = 2\n}\n",
                        "detekt-baseline.xml": self.baseline("MaxLineLength:Foo.kt$Foo$val")})
        self.write(file, "class Foo {\n    val long = 1\n    val other = 2\n    val added = 3\n}\n")
        self.assertEqual([True, False], self.marks(file, (2, "MaxLineLength"), (4, "MaxLineLength")))

    def test_revived_follows_a_moved_file_and_ignores_a_new_one_with_the_same_name(self):
        old, new = "src/main/kotlin/a/Types.kt", "src/main/kotlin/b/Types.kt"
        ids = self.baseline("ReturnCount:Types.kt$fun run()")
        self.on_master({old: "package a\nfun run() {}\n", "detekt-baseline.xml": ids})
        self.write(new, "package b\nfun run(x: Int) {}\n")
        self.assertEqual([False], self.marks(new, (2, "ReturnCount")), "a new file beside the baselined one")
        (self.wt / old).unlink()
        self.assertEqual([True], self.marks(new, (2, "ReturnCount")), "the baselined file, moved")

    def test_local_on_named_files_without_a_merge_base_lints_and_says_nothing_is_marked(self):
        self.write("src/main/kotlin/a/Bad.kt", "val x = BAD_STYLE\n")
        code, out = self.client("lint", "--local", "--base", "nope", "src/main/kotlin/a/Bad.kt")
        self.assertEqual(builder.EXIT_FAILED, code, out)
        self.assertIn("revived findings are not marked", out)
        self.assertIn("[UnusedPrivateProperty]", out)

    def test_finding_parts_reads_both_forms(self):
        self.assertEqual(("C:\\x\\Foo.kt", 12, "LongMethod"),
                         lint_local.finding_parts("C:\\x\\Foo.kt:12:5: Too long (66). [LongMethod]"))
        self.assertEqual(("C:\\x\\Bar.kts", 7, "MagicNumber"),
                         lint_local.finding_parts("MagicNumber - [bar] at C:\\x\\Bar.kts:7:9 - Signature=Bar$bar"))
        self.assertIsNone(lint_local.finding_parts("BUILD FAILED"))

    # -------------------------------------------------------------------------------- --fix on the changed lines (TLG-159)

    def test_fix_leaves_a_baselined_finding_outside_the_changed_lines_untouched(self):
        file = "src/main/kotlin/a/Mixed.kt"
        lines = ["package a", "val a = BAD_FORMAT", "val b = 1", "val c = 2", "val d = BAD_FORMAT", "val e = 3"]
        self.on_master({file: "\r\n".join(lines) + "\r\n",
                        "detekt-baseline.xml": self.baseline("ImportOrdering:Mixed.kt$val a = BAD_FORMAT",
                                                             "ImportOrdering:Mixed.kt$val d = BAD_FORMAT")})
        lines[2] = "val b = BAD_FORMAT + 1"            # committed, right under a baselined line
        (self.wt / file).write_bytes(("\r\n".join(lines) + "\r\n").encode())
        self.commit()
        lines[5] = "val e   =  3 // work in progress"  # not committed, nothing to correct
        (self.wt / file).write_bytes(("\r\n".join(lines) + "\r\n").encode())
        code, out = self.client("lint", "--fix")
        self.assertEqual(builder.EXIT_OK, code, out)
        lines[2] = "val b = GOOD_FORMAT + 1"
        self.assertEqual(("\r\n".join(lines) + "\r\n").encode(), (self.wt / file).read_bytes())
        self.assertIn(f"fixed: {file}", out)
        self.assertIn(f"dropped: {file}: 2 correction(s) outside the lines changed since", out)
        self.assertIn("at line 2, 5", out)
        self.assertIn("fixed 1 file(s); dropped 2 correction(s); no finding left", out)

    def test_fix_writes_nothing_when_every_correction_is_outside_the_changed_lines(self):
        file = "src/main/kotlin/a/Mixed.kt"
        self.on_master({file: "package a\nval a = BAD_FORMAT\nval b = 1\n",
                        "detekt-baseline.xml": self.baseline("ImportOrdering:Mixed.kt$val a = BAD_FORMAT")})
        self.write(file, "package a\nval a = BAD_FORMAT\nval b = 2\n")
        os.utime(self.wt / file, (1, 1))
        for argv in (("lint", "--fix"), ("lint", "--fix", file), ("lint", "--fix", "--all")):
            code, out = self.client(*argv)
            self.assertEqual(builder.EXIT_OK, code, out)
            self.assertNotIn("fixed: ", out)
            self.assertIn("dropped 1 correction(s)", out)
        self.assertEqual(1, (self.wt / file).stat().st_mtime)

    def test_fix_without_a_merge_base_is_refused(self):
        code, out = self.client("lint", "--fix", "--base", "nope", "src/main/kotlin/a/Clean.kt")
        self.assertEqual(builder.EXIT_USAGE, code, out)
        self.assertIn("no merge base", out)
        self.assertEqual([], self.calls())

    def keep(self, before: str, after: str, *changed: int) -> tuple[str, list[tuple[int, int]]]:
        """keep_changed with 1-based changed lines."""
        return lint_local.keep_changed(before, after, {n - 1 for n in changed})

    def test_keep_changed_never_applies_half_a_move(self):
        before = "import a\nimport d\nimport b\nimport c\n\nval x  = 1\n"
        after = "import a\nimport b\nimport c\nimport d\n\nval x = 1\n"
        self.assertEqual(("import a\nimport b\nimport c\nimport d\n\nval x  = 1\n", [(6, 6)]),
                         self.keep(before, after, 2))
        text, dropped = self.keep(before, after, 6)
        self.assertEqual("import a\nimport d\nimport b\nimport c\n\nval x = 1\n", text)
        self.assertTrue(dropped)

    def test_keep_changed_never_applies_half_a_pair_of_brackets(self):
        before = "if (a)\n    x()\nelse\n    y()\nz( 1)\n"
        after = "if (a) {\n    x()\n} else {\n    y()\n}\nz(1)\n"
        self.assertEqual("if (a) {\n    x()\n} else {\n    y()\n}\nz( 1)\n", self.keep(before, after, 1)[0])
        self.assertEqual("if (a)\n    x()\nelse\n    y()\nz(1)\n", self.keep(before, after, 5)[0])

    def test_keep_changed_never_applies_half_a_moved_comma(self):
        before, after = "f(a\n    , b)\n", "f(a,\n    b)\n"
        for line in (1, 2):
            self.assertEqual((after, []), self.keep(before, after, line))
        self.assertEqual(before, self.keep(before, after, 9)[0])

    def test_keep_changed_inserts_and_removes_lines_beside_a_changed_line(self):
        before, after = "a\nb\nc\nd\nf\n\n\ne\n", "a\n\nb\nc\n\nd\nf\n\ne\n"
        self.assertEqual("a\n\nb\nc\nd\nf\n\n\ne\n", self.keep(before, after, 2)[0])
        text, dropped = self.keep(before, after, 6, 7)
        self.assertEqual("a\nb\nc\nd\nf\n\ne\n", text)
        self.assertEqual([(2, 2), (4, 4)], dropped)

    def test_keep_changed_keeps_each_line_end(self):
        self.assertEqual("a\r\nX\r\nb\nc", self.keep("a\r\nx\r\nb\nc", "a\nX\nb\nc\n", 2)[0])
        self.assertEqual("a\nb\n", self.keep("a\nb", "a\nb\n", 2)[0])
        self.assertEqual(("a\nb", [(2, 2)]), self.keep("a\nb", "a\nb\n", 1))

    def test_fix_overlay_turns_autocorrect_on_and_indentation_off(self):
        self.assertIn("autoCorrect: true", lint_local.FIX_OVERLAY)
        self.assertIn("Indentation:\n    active: false", lint_local.FIX_OVERLAY)

    def test_no_java_is_a_host_failure(self):
        self.write("src/main/kotlin/a/A2.kt", "package a\n")
        with unittest.mock.patch.object(lint_local, "java_cmd", return_value=None):
            code, out = self.client("lint", "--local")
        self.assertEqual(builder.EXIT_INFRA, code, out)
        self.assertIn("queued build.sh lint", out)

    # ------------------------------------------------------------------------------------------------------- refusals

    def test_refusals(self):
        for argv, text in [
            (("lint", "--local", "--baseline"), "--baseline"),
            (("lint", "--fix", "--baseline"), "--baseline"),
            (("lint", "--all"), "apply to lint --local"),
            (("lint", "--base", "master"), "apply to lint --local"),
            (("test", "--local"), "lint only"),
            (("lint", "--local", "--tests", "a.B"), "take only"),
            (("lint", "--local", "--rerun"), "take only"),
            (("lint", "--local", "--all", "src/main/kotlin/a/Clean.kt"), "not both"),
            (("lint", "--local", "--module", "nope"), "unknown module"),
            (("lint", "--local", "build.gradle.kts"), "detekt sources"),
            (("lint", "--local", "--base", "no-such-branch"), "no merge base"),
        ]:
            code, out = self.client(*argv)
            self.assertEqual(builder.EXIT_USAGE, code, f"{argv}: {out}")
            self.assertIn(text, out, argv)
        self.assertEqual([], self.calls())

    def test_plain_lint_still_goes_to_the_queue(self):
        code, out = self.client("lint", "--module", "root")
        self.assertEqual(builder.EXIT_DOWN, code, out)  # no builder in the test spool: the queued path was taken

    # ---------------------------------------------------------------------------------------------------------- jars

    def test_jars_are_downloaded_once_and_checked(self):
        folder = Path(self.tmp.name) / "fresh"
        blobs = {url: f"jar {key}".encode() for key, (_, url, _) in lint_local.JARS.items()}
        pinned = {k: (n, u, hashlib.sha256(blobs[u]).hexdigest()) for k, (n, u, _) in lint_local.JARS.items()}
        fetched: list[str] = []

        def fetch(url):
            fetched.append(url)
            return blobs[url]
        with unittest.mock.patch.object(lint_local, "JARS", pinned):
            paths = lint_local.ensure_jars(folder, lambda _: None, fetch)
            self.assertEqual(blobs[pinned["cli"][1]], paths["cli"].read_bytes())
            lint_local.ensure_jars(folder, lambda _: None, fetch)
        self.assertEqual(2, len(fetched), "the second call finds the jars there")

    def test_a_jar_with_the_wrong_checksum_is_never_moved_into_place(self):
        folder = Path(self.tmp.name) / "bad"
        with self.assertRaises(OSError):
            lint_local.ensure_jars(folder, lambda _: None, lambda url: b"tampered")
        self.assertEqual([], [p.name for p in folder.iterdir() if p.suffix == ".jar" or p.name.endswith(".tmp")])

    def test_pinned_version_matches_the_gradle_catalog(self):
        catalog = (Path(__file__).resolve().parents[2] / "gradle/libs.versions.toml").read_text()
        self.assertIn(f'detekt = "{lint_local.DETEKT_VERSION}"', catalog)


if __name__ == "__main__":
    unittest.main()
