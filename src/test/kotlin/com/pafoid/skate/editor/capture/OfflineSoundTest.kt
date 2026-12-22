package com.pafoid.skate.editor.capture

import com.pafoid.skate.engine.audio.SilentAudioDevice
import com.pafoid.skate.engine.audio.replay.LoopbackAudioDevice
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import com.pafoid.skate.engine.audio.AudioDevice as Device

class OfflineSoundTest {
    @Test
    fun SampleClock_CarriesTheRemainder_SoSoundNeverDriftsFromTheSteps() {
        val clock = SampleClock(48_000)
        val steps = List(7_000) { clock.advance(1f / 70f) }
        assertEquals(setOf(685, 686), steps.toSet())
        assertEquals((7_000 * (1f / 70f).toDouble() * 48_000).toInt(), steps.sum(), "100 s of samples")
    }

    @Test
    fun Device_IsTheLoopback_WhereThereIsOne_ElseTheMachinesOwn() {
        val loopback = object : Device by SilentAudioDevice {
            override fun isLoopbackSupported() = true
        }
        assertTrue(OfflineSound.device(loopback) is LoopbackAudioDevice)
        assertSame(SilentAudioDevice, OfflineSound.device(SilentAudioDevice))
    }
}
