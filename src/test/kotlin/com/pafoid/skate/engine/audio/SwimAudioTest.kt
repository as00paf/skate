package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.assets.loaders.SoundLoader
import com.pafoid.skate.engine.core.LoggerService
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** AUD-23 (GPL-29 §6A, §7): the swim clips and the breath state behind the gasp and the heartbeat. */
class SwimAudioTest {

    @Test
    fun EveryBundledSwimClip_IsThere_AndTheSoundLoaderDecodesItAsMono() {
        val loader = SoundLoader(mockk<LoggerService>(relaxed = true))
        assertEquals(7, SwimSounds.ALL.toSet().size)
        for (clip in SwimSounds.ALL) {
            val file = File("assets", clip.removePrefix("engine:"))
            assertTrue(file.isFile, "missing $file")
            assertEquals(1, loader.decodeWav(file).channels, "$file: 3D sounds must be mono")
        }
        assertTrue(File("assets/Sounds/Swim/CREDITS.txt").readText().contains("CC0"))
    }

    @Test
    fun StrokeMarkers() {
        assertTrue(SwimSounds.isStroke("swim_stroke"))
        assertTrue(SwimSounds.isStroke("swim_stroke_l"))
        assertFalse(SwimSounds.isStroke("footstep_l"))
    }

    @Test
    fun Breath_GaspsOnlyAfterTheWarning_EvenWhenTheRefillComesFirst() {
        val breath = SwimBreath()
        breath.breathChanged(0.5f, warning = false)
        assertFalse(breath.surfaced(), "surfacing above the warning does not gasp")

        breath.breathChanged(0.29f, warning = true)
        assertTrue(breath.heartbeat)
        breath.breathChanged(0.35f, warning = false) // refilling, same frame as the surfacing
        assertFalse(breath.heartbeat)
        assertTrue(breath.surfaced())
        assertFalse(breath.surfaced(), "once")
    }

    @Test
    fun Breath_NoHeartbeatWhenEmpty_AndAFullRefillForgetsTheWarning() {
        val breath = SwimBreath()
        breath.breathChanged(0.1f, warning = true)
        assertTrue(breath.heartbeat)
        breath.breathChanged(0f, warning = true) // drowned: bails and respawns
        assertFalse(breath.heartbeat)
        breath.breathChanged(1f, warning = false) // respawned full
        assertFalse(breath.surfaced())
    }
}
