package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

/**
 * The engine lives in two modules: `engine-runtime` (every platform) and `engine-desktop`. A Kotlin file under the
 * editor's `src/main/kotlin/com/pafoid/skate/engine` (a branch that added it before the engine moved) would compile
 * silently into the editor; move it with `git mv` into the module where it belongs. The `game` package is going away:
 * no module's `src/main/kotlin/com/pafoid/skate/game` may gain a file beyond
 * [EngineGameBoundaryGuardTest.GAME_PACKAGE_ALLOWED].
 *
 * Tests live in the module of the code they test. The root project's `src/test/kotlin/com/pafoid/skate/engine` keeps
 * only the files listed in `src/test/resources/architecture/root-engine-tests.txt` (the engine tests from before the
 * move). The list only shrinks: a new engine test goes into `engine-runtime/src/test/kotlin` (or `engine-desktop`
 * when it needs desktop classes), and a moved or deleted file leaves the list.
 */
class ModuleLayoutGuardTest {

    @Test
    fun EngineAndGameSources_LiveInTheEngineModules() {
        assertEquals(emptyList<String>(), strayFiles(MainSources.repo, EngineGameBoundaryGuardTest.GAME_PACKAGE_ALLOWED))
        val engine = SourceModules.engine
        val expected = listOf("engine-runtime", "engine-desktop")
        assertTrue(engine.containsAll(expected), "settings.gradle: ${SourceModules.all}")
        assertTrue(MainSources.dirs("engine").size == engine.size, "engine/ is split across $engine")
    }

    @Test
    fun RootEngineTests_OnlyTheListedFilesStayInTheRootProject() {
        val listed = ROOT_ENGINE_TESTS.readLines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val found = rootEngineTests(MainSources.repo)
        assertTrue(found.isNotEmpty() || listed.isEmpty(), "no root engine tests found under ${MainSources.repo}")
        assertEquals(emptyList<String>(), ratchetProblems(found, listed))
    }

    @Test
    fun SourceModules_ReadEveryIncludeOfTheSettingsScript() {
        val settings = """
            rootProject.name = 'skate'
            // include(':old')
            include(':engine-runtime', ':engine-desktop')
            include ':tools:cli'
            if (android) {
                include(":android")
            }
        """.trimIndent()
        val expected = listOf("engine-runtime", "engine-desktop", "tools/cli", "android")
        assertEquals(expected, SourceModules.included(settings))
    }

    @Test
    fun RatchetProblems_NameTheModuleForANewTestAndTheStaleListEntries() {
        val problems = ratchetProblems(
            found = listOf("engine/physics3d/OldTest.kt", "engine/physics3d/NewTest.kt"),
            listed = setOf("engine/physics3d/OldTest.kt", "engine/render/MovedTest.kt"),
        )
        assertEquals(2, problems.size, problems.joinToString("\n"))
        val target = "engine-runtime/src/test/kotlin/com/pafoid/skate/engine/physics3d/NewTest.kt"
        assertTrue(target in problems[0], problems[0])
        assertTrue("engine/render/MovedTest.kt" in problems[1], problems[1])
        assertEquals(emptyList<String>(), ratchetProblems(listOf("engine/a/ATest.kt"), setOf("engine/a/ATest.kt")))
    }

    @Test
    fun StrayFiles_FindsKotlinFilesUnderTheOldEnginePaths() {
        val repo = Files.createTempDirectory("layout").toFile()
        try {
            File(repo, "src/main/kotlin/com/pafoid/skate/engine/core/New.kt").apply { parentFile.mkdirs() }.writeText("")
            File(repo, "src/main/kotlin/com/pafoid/skate/game/notes.md").apply { parentFile.mkdirs() }.writeText("")
            File(repo, "src/main/kotlin/com/pafoid/skate/editor/Editor.kt").apply { parentFile.mkdirs() }.writeText("")
            File(repo, "engine-runtime/src/main/kotlin/com/pafoid/skate/engine/core/Engine.kt").apply { parentFile.mkdirs() }.writeText("")
            File(repo, "engine-runtime/src/main/kotlin/com/pafoid/skate/game/Old.kt").apply { parentFile.mkdirs() }.writeText("")
            File(repo, "engine-desktop/src/main/kotlin/com/pafoid/skate/game/New.kt").apply { parentFile.mkdirs() }.writeText("")
            File(repo, "android/src/main/kotlin/com/pafoid/skate/game/New.kt").apply { parentFile.mkdirs() }.writeText("")
            assertEquals(
                listOf(
                    "android/src/main/kotlin/com/pafoid/skate/game/New.kt",
                    "engine-desktop/src/main/kotlin/com/pafoid/skate/game/New.kt",
                    "src/main/kotlin/com/pafoid/skate/engine/core/New.kt",
                ),
                strayFiles(repo, allowedGame = setOf("engine-runtime/src/main/kotlin/com/pafoid/skate/game/Old.kt")),
            )
        } finally {
            repo.deleteRecursively()
        }
    }

    private companion object {
        const val ROOT_TESTS = "src/test/kotlin/com/pafoid/skate"
        val ROOT_ENGINE_TESTS = File(MainSources.repo, "src/test/resources/architecture/root-engine-tests.txt")

        fun strayFiles(repo: File, allowedGame: Set<String>): List<String> {
            val engine = kotlinFiles(repo, "src/main/kotlin/com/pafoid/skate/engine")
            val game = SourceModules.all
                .flatMap { kotlinFiles(repo, SourceModules.path(it, "src/main/kotlin/com/pafoid/skate/game")) }
                .filterNot { it in allowedGame }
            return (engine + game).sorted()
        }

        /** The root project's engine test files, relative to `com/pafoid/skate/` (`engine/render/XTest.kt`). */
        fun rootEngineTests(repo: File): List<String> =
            kotlinFiles(repo, "$ROOT_TESTS/engine").map { it.removePrefix("$ROOT_TESTS/") }.sorted()

        /** A line per root engine test not on [listed] (with where it goes instead), then one for the stale entries. */
        fun ratchetProblems(found: List<String>, listed: Set<String>): List<String> {
            val added = found.filterNot { it in listed }.map { rel ->
                "$ROOT_TESTS/$rel is a new engine test in the root project: move it to " +
                    "engine-runtime/src/test/kotlin/com/pafoid/skate/$rel (engine-desktop/src/test/kotlin/... " +
                    "when it needs desktop classes: launcher, export, the GL/Vulkan/GLFW/OpenAL backends). " +
                    "Only a test that needs the editor or templates stays in root, added to " +
                    "${ROOT_ENGINE_TESTS.name} with the lead's agreement."
            }
            val stale = listed.filterNot { it in found }.sorted()
            if (stale.isEmpty()) return added
            val header = "these ${ROOT_ENGINE_TESTS.name} entries left the root project, delete them:\n"
            return added + (header + stale.joinToString("\n"))
        }

        fun kotlinFiles(repo: File, dir: String): List<String> = File(repo, dir)
            .walkTopDown().filter { it.isFile && it.extension == "kt" }
            .map { it.relativeTo(repo).invariantSeparatorsPath }
            .toList()
    }
}
