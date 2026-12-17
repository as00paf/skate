package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.io.path.readText

/**
 * Engine (which needs a GL context, so is not built in unit tests) wires the frame-rate row and water events
 * for every game; games must not add their own water wiring.
 */
class EngineWaterWiringGuardTest {
    private val engine = MainSources.path("engine/core/Engine.kt").readText()

    @Test
    fun EngineWiring_RegistersTheFrameRateRow() {
        assertTrue(engine.contains("GameOptions().also(EngineWiring::registerFrameRate)"))
    }

    @Test
    fun EngineWiring_AudioSystemGetsTheEventSystem() {
        assertTrue(
            Regex("""AudioSystem\([^)]*localPath,\s*eventSystem\)""").containsMatchIn(engine),
            "Engine must pass eventSystem to AudioSystem so splashes hear WaterEntered (AUD-01)",
        )
    }

    @Test
    fun EngineWiring_RespawnSystemListensToWater() {
        assertTrue(Regex("""EngineWiring\.connectWater\(\s*RespawnSystem\(""").containsMatchIn(engine))
    }

    @Test
    fun EngineWiring_GameCodeDoesNotWireWaterItself() {
        val game = MainSources.files("game")
        val listens = Regex("""RespawnSystem[^\n]*\.listenTo\(""")
        val offenders = game.filter { listens.containsMatchIn(SourceIndex.text(it)) }.map { it.name }.toList()
        assertFalse(offenders.isNotEmpty(), "Water wiring belongs in Engine (ECS-18): $offenders")
    }
}
