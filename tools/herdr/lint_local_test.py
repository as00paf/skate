#!/usr/bin/env python3
"""Offline tests of build.sh lint --local / --fix (TLG-129, TLG-108) against a fake java. Run: tools/herdr/lint-local.test.sh"""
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
# rewrites BAD_FORMAT with --auto-correct, and fails like detekt on a file holding CRASH.
FAKE_JAVA = textwrap.dedent(r'''
    import json, os, sys
    args = sys.argv[1:]
    with open(os.environ["FAKE_JAVA_LOG"], "a") as f:
        f.write(json.dumps(args) + "\n")
    fix = "--auto-correct" in args
    found = 0
    for p in args[args.index("--input") + 1].split(","):
        text = open(p, newline="").read()
        if "CRASH" in text:
            print("Exception in thread \"main\" java.lang.IllegalStateException: parse error", file=sys.stderr)
            sys.exit(1)
        if fix and "BAD_FORMAT" in text:
            open(p, "w", newline="").write(text.replace("BAD_FORMAT", "GOOD_FORMAT"))
        for i, line in enumerate(text.splitlines(), 1):
            for tag, rule in (("BAD_FORMAT", "ImportOrdering"), ("BAD_STYLE", "UnusedPrivateProperty")):
                if tag in line:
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
