#!/usr/bin/env python3
"""Offline tests of tools/herdr/module-split.py (TLG-61) on fixture trees. Run: python3 tools/herdr/module_split_test.py"""
import importlib.util
import subprocess
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
_spec = importlib.util.spec_from_file_location("module_split", HERE / "module-split.py")
ms = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(ms)

PKG = "src/main/kotlin/com/pafoid/skate"


def write(root, rel, text=""):
    p = root / rel
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(text, encoding="utf-8")


def fixture(root):
    """A tiny tree: runtime engine code, a desktop window, a desktop GL backend, editor code and resources."""
    write(root, f"{PKG}/engine/core/Engine.kt", "package com.pafoid.skate.engine.core\n\nclass Engine { val h: Host? = null }\n")
    write(root, f"{PKG}/engine/core/Host.kt", "package com.pafoid.skate.engine.core\n\ninterface Host\n")
    write(root, f"{PKG}/engine/core/Window.kt",
          "package com.pafoid.skate.engine.core\n\nclass Window : Host { private fun log() = Engine() }\n")
    write(root, f"{PKG}/engine/render/rhi/opengl/GlBuffer.kt", "package com.pafoid.skate.engine.render.rhi.opengl\n\nclass GlBuffer\n")
    write(root, f"{PKG}/engine/render/rhi/vulkan/GlslToVulkan.kt",
          "package com.pafoid.skate.engine.render.rhi.vulkan\n\nobject GlslToVulkan\n")
    write(root, f"{PKG}/game/GameMain.kt",
          "package com.pafoid.skate.game\n\nimport com.pafoid.skate.engine.core.Window\n\nfun main() { Window() }\n")
    write(root, f"{PKG}/editor/Editor.kt",
          "package com.pafoid.skate.editor\n\nimport com.pafoid.skate.engine.core.Engine\n\nclass Editor(val e: Engine)\n")
    write(root, f"{PKG}/Main.kt", "package com.pafoid.skate\n\nval engine = 1\n")
    write(root, "src/main/resources/META-INF/services/com.pafoid.skate.engine.core.Host", "com.pafoid.skate.engine.core.Window\n")
    write(root, "src/main/resources/textures/default.png", "png")
    write(root, "src/main/resources/textures/lightbulb.png", "png")
    write(root, "src/main/resources/editor/strings/a.properties", "a=b\n")


class Rules(unittest.TestCase):
    def test_sources_are_placed_by_their_final_home(self):
        self.assertEqual(ms.RUNTIME, ms.place_source("engine/ecs/Scene.kt"))
        self.assertEqual(ms.DESKTOP, ms.place_source("engine/render/rhi/opengl/GlBuffer.kt"))
        self.assertEqual(ms.RUNTIME, ms.place_source("engine/render/rhi/vulkan/GlslToVulkan.kt"))
        self.assertEqual(ms.DESKTOP, ms.place_source("engine/render/rhi/vulkan/VkCore.kt"))
        self.assertEqual(ms.DESKTOP, ms.place_source("engine/core/Window.kt"))
        self.assertEqual(ms.DESKTOP, ms.place_source("game/GameMain.kt"))
        self.assertEqual(ms.RUNTIME, ms.place_source("game/samples/FeatureShowcase.kt"))
        self.assertIsNone(ms.place_source("editor/Editor.kt"))
        self.assertIsNone(ms.place_source("templates/Templates.kt"))
        self.assertIsNone(ms.place_source("Main.kt"))

    def test_resources_follow_their_loaders(self):
        self.assertEqual(ms.DESKTOP, ms.place_resource("META-INF/services/x.Y"))
        self.assertEqual(ms.DESKTOP, ms.place_resource("scripting/ts-prelude.js"))
        self.assertEqual(ms.RUNTIME, ms.place_resource("textures/default.png"))
        self.assertEqual(ms.RUNTIME, ms.place_resource("fonts/a.otf"))
        self.assertEqual(ms.RUNTIME, ms.place_resource("samples/showcase/a.json"))
        self.assertIsNone(ms.place_resource("textures/lightbulb.png"))
        self.assertIsNone(ms.place_resource("editor/strings/a.properties"))
        self.assertIsNone(ms.place_resource("fontsx/a.otf"))


class Dependencies(unittest.TestCase):
    def test_imports_same_package_and_qualified_names_but_not_comments_private_or_members(self):
        q = "com.pafoid.skate"
        deps = ms.dependencies({
            "a/A.kt": f"package {q}.a\n\nimport {q}.b.B\n\nclass A {{ val c = C(); val q = {q}.d.D() }}\n// E()\n",
            "a/C.kt": f"package {q}.a\n\nclass C\n",
            "a/E.kt": f"package {q}.a\n\nclass E\nprivate fun C() = 1\n",
            "b/B.kt": f"package {q}.b\n\nclass B {{\n    fun C() = 1\n}}\n",
            "d/D.kt": f"package {q}.d\n\nclass D\n",
        })
        self.assertEqual({"b/B.kt", "a/C.kt", "d/D.kt"}, deps["a/A.kt"])
        self.assertEqual(set(), deps["b/B.kt"])

    def test_longest_known_package_wins(self):
        deps = ms.dependencies({
            "M.kt": "package com.pafoid.skate\n\nval engine = 1\n",
            "engine/X.kt": "package com.pafoid.skate.engine\n\nimport com.pafoid.skate.engine.Y\n\nclass X\n",
            "engine/Y.kt": "package com.pafoid.skate.engine\n\nclass Y\n",
        })
        self.assertEqual({"engine/Y.kt"}, deps["engine/X.kt"])


class Plan(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        fixture(self.root)
        self.rules = (ms.DESKTOP_FILES, ms.DESKTOP_EXCEPTIONS)
        ms.DESKTOP_FILES = {"engine/core/Window.kt", "game/GameMain.kt"}

    def tearDown(self):
        ms.DESKTOP_FILES, ms.DESKTOP_EXCEPTIONS = self.rules
        self.tmp.cleanup()

    def test_clean_tree_has_no_drift_and_lists_the_moves(self):
        p = ms.plan(self.root)
        self.assertEqual([], p["drift"])
        self.assertEqual({"engine-runtime": 3, "engine-desktop": 3, "root": 2}, p["counts"])
        moves = dict(p["moves"])
        self.assertEqual("engine-desktop/src/main/kotlin/com/pafoid/skate/engine/core/Window.kt",
                         moves[f"{PKG}/engine/core/Window.kt"])
        self.assertEqual("engine-runtime/src/main/resources/textures/default.png",
                         moves["src/main/resources/textures/default.png"])
        self.assertNotIn("src/main/resources/textures/lightbulb.png", moves)
        self.assertNotIn(f"{PKG}/editor/Editor.kt", moves)

    def test_runtime_to_desktop_and_engine_to_editor_references_are_drift(self):
        write(self.root, f"{PKG}/engine/core/Boot.kt", "package com.pafoid.skate.engine.core\n\nval w = Window()\n")
        write(self.root, f"{PKG}/engine/Ui.kt",
              "package com.pafoid.skate.engine\n\nimport com.pafoid.skate.editor.Editor\n\nval x: Editor? = null\n")
        drift = ms.plan(self.root)["drift"]
        self.assertIn("engine/core/Boot.kt (runtime) -> engine/core/Window.kt (desktop)", drift)
        self.assertTrue(any(d.startswith("engine/Ui.kt (engine-runtime) -> editor/Editor.kt") for d in drift), drift)

    def test_a_rule_naming_a_missing_file_is_drift(self):
        ms.DESKTOP_FILES = ms.DESKTOP_FILES | {"engine/core/Gone.kt"}
        self.assertIn("rule names a missing file: engine/core/Gone.kt", ms.plan(self.root)["drift"])


class Apply(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        fixture(self.root)
        write(self.root, "settings.gradle", "include(':engine-runtime', ':engine-desktop')\n")
        self.rules = ms.DESKTOP_FILES
        ms.DESKTOP_FILES = {"engine/core/Window.kt", "game/GameMain.kt"}
        for cmd in (["init", "-q", "-b", "master"], ["add", "-A"],
                    ["-c", "user.name=t", "-c", "user.email=t@t", "commit", "-q", "-m", "init"]):
            subprocess.run(["git", *cmd], cwd=self.root, check=True)

    def tearDown(self):
        ms.DESKTOP_FILES = self.rules
        self.tmp.cleanup()

    def git(self, *args):
        return subprocess.run(["git", *args], cwd=self.root, capture_output=True, text=True, check=True).stdout

    def test_moves_every_file_in_one_pure_rename_commit_and_is_idempotent(self):
        self.assertEqual(0, ms.cmd_apply(self.root, "master", commit=False))
        self.git("-c", "user.name=t", "-c", "user.email=t@t", "commit", "-q", "-m", "move")
        status = self.git("show", "--name-status", "--format=", "-M100%", "HEAD").split("\n")
        self.assertTrue(status[0])
        self.assertTrue(all(line.startswith("R100") for line in status if line), status)
        self.assertTrue((self.root / "engine-desktop/src/main/kotlin/com/pafoid/skate/game/GameMain.kt").is_file())
        self.assertTrue((self.root / "engine-runtime/src/main/kotlin/com/pafoid/skate/engine/core/Engine.kt").is_file())
        self.assertTrue((self.root / "engine-desktop/src/main/resources/META-INF/services/com.pafoid.skate.engine.core.Host").is_file())
        self.assertTrue((self.root / f"{PKG}/editor/Editor.kt").is_file())
        self.assertFalse((self.root / f"{PKG}/engine").exists())
        self.assertTrue((self.root / "src/main/resources/textures/lightbulb.png").is_file())
        self.assertEqual(0, ms.cmd_apply(self.root, "master", commit=False))
        self.assertEqual("", self.git("status", "--porcelain"))

    def test_refuses_a_dirty_tree_and_missing_modules(self):
        write(self.root, "dirty.txt", "x")
        self.assertEqual(2, ms.cmd_apply(self.root, "", commit=False))
        (self.root / "dirty.txt").unlink()
        write(self.root, "settings.gradle", "include(':tools:cli')\n")
        self.git("-c", "user.name=t", "-c", "user.email=t@t", "commit", "-qam", "no modules")
        self.assertEqual(2, ms.cmd_apply(self.root, "", commit=False))

    def test_check_branches_reports_files_added_at_the_old_paths(self):
        self.git("checkout", "-q", "-b", "agents/x")
        write(self.root, f"{PKG}/engine/core/New.kt", "package com.pafoid.skate.engine.core\n\nclass New\n")
        self.git("add", "-A")
        self.git("-c", "user.name=t", "-c", "user.email=t@t", "commit", "-q", "-m", "add")
        self.git("checkout", "-q", "master")
        self.assertEqual(0, ms.cmd_apply(self.root, "", commit=False))
        self.git("-c", "user.name=t", "-c", "user.email=t@t", "commit", "-q", "-m", "move")
        self.assertEqual(1, ms.cmd_check_branches(self.root, "HEAD", ["agents/x"]))


class JarDiff(unittest.TestCase):
    def test_only_the_new_module_files_are_expected(self):
        with tempfile.TemporaryDirectory() as d:
            before, after = Path(d) / "a.jar", Path(d) / "b.jar"
            with zipfile.ZipFile(before, "w") as z:
                for n in ("A.class", "META-INF/skate.kotlin_module"):
                    z.writestr(n, "x")
            with zipfile.ZipFile(after, "w") as z:
                for n in ("A.class", "META-INF/skate.kotlin_module", "META-INF/engine-runtime.kotlin_module"):
                    z.writestr(n, "x")
            self.assertEqual(0, ms.cmd_jar_diff(before, after))
            self.assertEqual(1, ms.cmd_jar_diff(after, before))


if __name__ == "__main__":
    unittest.main()
