package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Paths

class EngineGameLayeringGuardTest {

    // Known legacy dependencies; this set must only shrink. GameMain.kt (the launcher, moved out of game/) still calls
    // SkateGameplay until skate is built into the engine.
    private val legacy = setOf(
        "PrefabsGenerator.kt", "Animator.kt", "GameMain.kt"
    )

    @Test
    fun EngineLayering_EventsDoNotImportGame() {
        val offenders = MainSources.paths("engine/events").filter { f ->
            Files.readAllLines(f).any { it.trimStart().startsWith("import com.pafoid.skate.game.") }
        }.map { it.fileName.toString() }
        assertTrue(offenders.isEmpty(), "engine/events must not import game: $offenders")
    }

    @Test
    fun EngineLayering_NoNewEngineToGameImports() {
        val offenders = MainSources.paths("engine").filter { f ->
            f.fileName.toString() !in legacy &&
                Files.readAllLines(f).any { it.trimStart().startsWith("import com.pafoid.skate.game.") }
        }.map { it.fileName.toString() }
        assertTrue(offenders.isEmpty(), "engine must not import game: $offenders")
    }
}
