package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

/**
 * The engine lives in two modules: `engine-runtime` (every platform) and `engine-desktop`. A Kotlin file under the
 * editor's `src/main/kotlin/com/pafoid/skate/engine` or `.../game` (a branch that added it before the engine moved)
 * would compile silently into the editor; move it with `git mv` into the module where it belongs.
 */
class ModuleLayoutGuardTest {

    @Test
    fun EngineAndGameSources_LiveInTheEngineModules() {
        assertEquals(emptyList<String>(), strayFiles(MainSources.repo))
        assertTrue(MainSources.dirs("engine").size == 2, "engine/ is split across engine-runtime and engine-desktop")
    }

    @Test
    fun StrayFiles_FindsKotlinFilesUnderTheOldEnginePaths() {
        val repo = Files.createTempDirectory("layout").toFile()
        try {
            File(repo, "src/main/kotlin/com/pafoid/skate/engine/core/New.kt").apply { parentFile.mkdirs() }.writeText("")
            File(repo, "src/main/kotlin/com/pafoid/skate/game/notes.md").apply { parentFile.mkdirs() }.writeText("")
            File(repo, "src/main/kotlin/com/pafoid/skate/editor/Editor.kt").apply { parentFile.mkdirs() }.writeText("")
            assertEquals(listOf("src/main/kotlin/com/pafoid/skate/engine/core/New.kt"), strayFiles(repo))
        } finally {
            repo.deleteRecursively()
        }
    }

    private companion object {
        fun strayFiles(repo: File): List<String> = listOf("engine", "game")
            .map { File(repo, "src/main/kotlin/com/pafoid/skate/$it") }
            .flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
            .map { it.relativeTo(repo).invariantSeparatorsPath }
            .sorted()
    }
}
