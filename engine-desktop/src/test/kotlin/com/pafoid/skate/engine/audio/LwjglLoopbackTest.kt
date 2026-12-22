package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.audio.replay.AudioReplayFrame
import com.pafoid.skate.engine.audio.replay.OfflineAudioMixer
import com.pafoid.skate.engine.audio.replay.ReplayVoicePlayer
import com.pafoid.skate.engine.core.LoggerService
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The real OpenAL Soft loopback device (`ALC_SOFT_loopback`): no sound card is needed, so it runs headless. Skipped
 * where the OpenAL natives do not load.
 */
class LwjglLoopbackTest {
    private val logger = mockk<LoggerService>(relaxed = true)
    private val device = LwjglAudioDevice()

    /** A 440 Hz sine at half scale, [rate] Hz mono, endless. */
    private class SineDecoder(override val sampleRate: Int) : PcmStreamDecoder {
        override val channels = 1
        private var frame = 0L
        override fun read(out: ShortArray): Int {
            for (i in out.indices) out[i] = (sin(2 * PI * 440 * (frame++) / sampleRate) * 16_000).toInt().toShort()
            return out.size
        }
        override fun rewind() {
            frame = 0
        }
        override fun close() = Unit
    }

    private fun assumeLoopback() =
        assumeTrue(runCatching { device.isLoopbackSupported() }.getOrDefault(false), "no OpenAL loopback here")

    private fun rms(samples: FloatArray): Double = sqrt(samples.sumOf { it.toDouble() * it } / samples.size)

    @Test
    fun aVoice_IsMixedIntoMemory() {
        assumeLoopback()
        OfflineAudioMixer(device, logger).use { mixer ->
            assertTrue(mixer.init())
            val player = ReplayVoicePlayer(mixer.engine, logger, decoders = { _, _ -> SineDecoder(48_000) }) {
                SoundImportSettings()
            }
            val frame = AudioReplayFrame(1)
            checkNotNull(frame.add()).apply {
                id = 1
                clip = "sine"
                relative = true
                gain = 1f
            }
            val out = FloatArray(4800 * 2)
            repeat(3) {
                mixer.onContext { player.sync(frame, restart = it == 0) }
                mixer.render(out, 4800)
            }
            mixer.onContext { player.close() }
            assertTrue(rms(out) > 0.1, "rms ${rms(out)}")
        }
    }

    @Test
    fun nothingPlaying_RendersSilence() {
        assumeLoopback()
        OfflineAudioMixer(device, logger).use { mixer ->
            assertTrue(mixer.init())
            val out = FloatArray(1000 * 2) { 1f }
            mixer.render(out, 1000)
            assertEquals(0.0, rms(out), 1e-6)
        }
    }

    @Test
    fun theLoopbackContext_IsNeverLeftCurrent() {
        assumeLoopback()
        val before = device.currentContext()
        OfflineAudioMixer(device, logger).use { mixer ->
            mixer.init()
            assertEquals(before, device.currentContext())
            mixer.render(FloatArray(200), 100)
            assertEquals(before, device.currentContext())
        }
        assertEquals(before, device.currentContext())
    }
}
