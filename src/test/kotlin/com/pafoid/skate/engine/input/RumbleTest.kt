package com.pafoid.skate.engine.input

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RumbleTest {
    private class Recorder : RumbleBackend {
        override val supported = true
        val calls = mutableListOf<Triple<Int, Float, Float>>()
        override fun setRumble(pad: Int, strong: Float, weak: Float) {
            calls.add(Triple(pad, strong, weak))
        }
    }

    @Test
    fun Rumble_EffectRunsForDurationThenStops() {
        val b = Recorder(); val m = RumbleManager(b)
        m.play(0, 0.8f, 0.3f, 0.5f)
        m.update(0.1f)
        m.update(0.1f)
        assertEquals(listOf(Triple(0, 0.8f, 0.3f)), b.calls) // sent once while unchanged
        m.update(0.4f)
        assertEquals(Triple(0, 0f, 0f), b.calls.last())
        m.update(0.1f)
        assertEquals(2, b.calls.size)
    }

    @Test
    fun Rumble_ValuesAreClampedAndNewEffectReplacesOld() {
        val b = Recorder(); val m = RumbleManager(b)
        m.play(1, 5f, -1f, 1f)
        m.update(0.01f)
        assertEquals(Triple(1, 1f, 0f), b.calls.last())
        m.play(1, 0.5f, 0.5f, 1f)
        m.update(0.01f)
        assertEquals(Triple(1, 0.5f, 0.5f), b.calls.last())
    }

    @Test
    fun Rumble_StopAndInvalidInputs() {
        val b = Recorder(); val m = RumbleManager(b, maxPads = 2)
        m.play(0, 1f, 1f, 1f); m.update(0.01f)
        m.stopAll()
        assertEquals(Triple(0, 0f, 0f), b.calls.last())
        val n = b.calls.size
        m.play(5, 1f); m.play(0, 1f, 1f, 0f); m.update(0.1f)
        assertEquals(n, b.calls.size)
    }

    @Test
    fun Rumble_DefaultBackendIsUnsupportedNoOp() {
        val m = RumbleManager()
        assertFalse(m.supported)
        m.play(0, 1f); m.update(0.1f); m.stopAll()
    }

    @Test
    fun RumblePattern_EnvelopesFollowTheirShape() {
        val d = 1f
        assertEquals(1f, RumblePattern.CONSTANT.envelope(0.5f, d))
        assertEquals(1f, RumblePattern.PULSE.envelope(0.05f, d))
        assertEquals(0f, RumblePattern.PULSE.envelope(0.15f, d))
        assertEquals(1f, RumblePattern.PULSE.envelope(0.25f, d))
        assertEquals(0.25f, RumblePattern.RAMP_UP.envelope(0.25f, d), 1e-5f)
        assertEquals(0.75f, RumblePattern.RAMP_DOWN.envelope(0.25f, d), 1e-5f)
        assertEquals(1f, RumblePattern.HEARTBEAT.envelope(0.05f, d))
        assertEquals(0f, RumblePattern.HEARTBEAT.envelope(0.15f, d))
        assertEquals(1f, RumblePattern.HEARTBEAT.envelope(0.25f, d))
        assertEquals(0f, RumblePattern.HEARTBEAT.envelope(0.5f, d))
        assertEquals(0f, RumblePattern.WAVE.envelope(0f, d), 1e-5f)
        assertEquals(1f, RumblePattern.WAVE.envelope(RumblePattern.WAVE_PERIOD / 2f, d), 1e-5f)
    }

    @Test
    fun RumblePattern_ZeroOutsideTheEffect() {
        for (p in RumblePattern.entries) {
            assertEquals(0f, p.envelope(-0.1f, 1f), p.name)
            assertEquals(0f, p.envelope(1f, 1f), p.name)
            assertEquals(0f, p.envelope(0.5f, 0f), p.name)
            for (i in 0 until 100) {
                val v = p.envelope(i / 100f, 1f)
                assertTrue(v in 0f..1f, "${p.name} at ${i / 100f} = $v")
            }
        }
    }

    @Test
    fun Rumble_PatternScalesBothMotorsOverTime() {
        val b = Recorder(); val m = RumbleManager(b)
        m.play(0, 0.8f, 0.4f, 1f, RumblePattern.RAMP_DOWN)
        assertEquals(Triple(0, 0.8f, 0.4f), b.calls.last()) // starts on play, not on the next update
        m.update(0.5f)
        val (pad, strong, weak) = b.calls.last()
        assertEquals(0, pad)
        assertEquals(0.4f, strong, 1e-5f)
        assertEquals(0.2f, weak, 1e-5f)
        assertEquals(0.5f, m.progress(0), 1e-5f)
        assertEquals(strong to weak, m.output(0))
    }

    @Test
    fun Rumble_PulseTogglesTheMotors() {
        val b = Recorder(); val m = RumbleManager(b)
        m.play(2, 1f, 1f, 1f, RumblePattern.PULSE)
        m.update(0.15f)
        assertEquals(Triple(2, 0f, 0f), b.calls.last())
        m.update(0.1f)
        assertEquals(Triple(2, 1f, 1f), b.calls.last())
    }

    @Test
    fun Rumble_IsPlayingAndReadoutsWhenIdle() {
        val m = RumbleManager(maxPads = 2)
        assertFalse(m.isPlaying(0))
        assertEquals(0f, m.progress(0))
        assertEquals(0f to 0f, m.output(7))
        m.play(0, 0.5f, 0.5f, 0.3f)
        assertTrue(m.isPlaying(0))
        assertEquals(0.5f to 0.5f, m.output(0)) // kept even with the no-op backend, for the editor preview
        m.update(0.3f)
        assertFalse(m.isPlaying(0))
        assertEquals(0f to 0f, m.output(0))
    }
}
