package com.pafoid.skate.engine.audio

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** AUD-22 (GPL-29 §7.1): the mixer's underwater filter. */
class MixerUnderwaterTest {

    private val mixer = Mixer()
    private val filtered = listOf(BusId.MASTER, BusId.MUSIC, BusId.SFX)

    private fun run(submerged: Boolean, seconds: Float, dt: Float = 1f / 60f) {
        var t = 0f
        while (t < seconds - 1e-4f) { mixer.updateUnderwater(submerged, dt); t += dt }
    }

    private fun gainHF(id: BusId) = mixer.bus(id).effectiveLowPassGainHF

    @Test
    fun Diving_FadesEveryBusButUi_ToTheConfiguredLowPass_WithinTheFadeTime() {
        mixer.applyConfig(AudioConfig(underwaterLowPass = 0.2f, underwaterFade = 0.5f))
        run(true, 0.25f)
        for (id in filtered) assertTrue(gainHF(id) in 0.21f..0.99f, "$id halfway: ${gainHF(id)}")

        run(true, 0.25f)
        for (id in filtered) assertEquals(0.2f, gainHF(id), 1e-4f, "$id")
        assertEquals(1f, gainHF(BusId.UI), 1e-6f)
        assertEquals(1f, mixer.underwater, 1e-6f)
    }

    @Test
    fun TheDefaults_AreTheDesignsValues() {
        run(true, UnderwaterFilter.DEFAULT_FADE)
        assertEquals(0.12f, gainHF(BusId.SFX), 1e-4f)
        assertEquals(0.12f, gainHF(BusId.MUSIC), 1e-4f)
        assertEquals(1f, gainHF(BusId.UI), 1e-6f)
    }

    @Test
    fun Surfacing_RestoresEveryBus_IncludingItsOwnLowPass() {
        mixer.applyConfig(AudioConfig(sfxLowPass = 0.5f))
        run(true, 0.2f)
        assertEquals(0.5f * 0.12f, gainHF(BusId.SFX), 1e-4f)

        run(false, 0.1f)
        assertTrue(gainHF(BusId.SFX) in 0.07f..0.49f, "${gainHF(BusId.SFX)}")
        run(false, 0.1f)
        assertEquals(0.5f, gainHF(BusId.SFX), 1e-5f)
        assertEquals(1f, gainHF(BusId.MUSIC), 1e-5f)
        assertEquals(0f, mixer.underwater, 1e-6f)
    }

    @Test
    fun UnderWater_EveryBusButUi_GetsTheExtraReverbSend() {
        mixer.applyConfig(AudioConfig(underwaterReverbSend = 0.25f))
        assertEquals(0f, mixer.reverbSend(BusId.MUSIC, 0f), 1e-6f)
        run(true, 0.2f)
        assertEquals(0.25f, mixer.reverbSend(BusId.MUSIC, 0f), 1e-5f)
        assertEquals(1f, mixer.reverbSend(BusId.SFX, 1f), 1e-6f, "clamped")
        assertEquals(0f, mixer.reverbSend(BusId.UI, 0f), 1e-6f)
    }

    @Test
    fun Disabled_OrNoFade() {
        mixer.applyConfig(AudioConfig(underwaterEnabled = false))
        run(true, 1f)
        assertEquals(1f, gainHF(BusId.SFX), 1e-6f)

        mixer.applyConfig(AudioConfig(underwaterFade = 0f))
        mixer.updateUnderwater(true, 1f / 60f)
        assertEquals(0.12f, gainHF(BusId.SFX), 1e-5f)
    }

    @Test
    fun TheSettings_RoundTripThroughTheSnapshot() {
        val config = AudioConfig(underwaterEnabled = false, underwaterLowPass = 0.3f, underwaterFade = 0.4f, underwaterReverbSend = 0.1f)
        mixer.applyConfig(config)
        assertEquals(config, mixer.snapshot())
    }
}
