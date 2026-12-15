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
 */
class ModuleLayoutGuardTest {

    @Test
    fun EngineAndGameSources_LiveInTheEngineModules() {
        assertEquals(emptyList<String>(), strayFiles(MainSources.repo, EngineGameBoundaryGuardTest.GAME_PACKAGE_ALLOWED))
        assertTrue(MainSources.dirs("engine").size == 2, "engine/ is split across engine-runtime and engine-desktop")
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
        val MODULES = listOf("", "engine-runtime/", "engine-desktop/", "android/", "tools/cli/", "tools/mcp/")

        fun strayFiles(repo: File, allowedGame: Set<String>): List<String> {
            val engine = kotlinFiles(repo, "src/main/kotlin/com/pafoid/skate/engine")
            val game = MODULES.flatMap { kotlinFiles(repo, "${it}src/main/kotlin/com/pafoid/skate/game") }.filterNot { it in allowedGame }
            return (engine + game).sorted()
        }

        fun kotlinFiles(repo: File, dir: String): List<String> = File(repo, dir)
            .walkTopDown().filter { it.isFile && it.extension == "kt" }
            .map { it.relativeTo(repo).invariantSeparatorsPath }
            .toList()
    }
}
