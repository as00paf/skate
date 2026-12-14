package com.pafoid.skate.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pafoid.skate.android.audio.AndroidAudioDevice
import com.pafoid.skate.android.audio.OpenAlJni
import com.pafoid.skate.engine.audio.Al
import com.pafoid.skate.engine.audio.AudioDevices
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.BufferInfo
import com.pafoid.skate.engine.audio.ReverbPreset
import com.pafoid.skate.engine.core.LoggerService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.PI
import kotlin.math.sin

/**
 * OpenAL Soft on the device: the engine's [AudioEngine] opens it through the registered [AndroidAudioDevice]
 * (Oboe, so AAudio), then a mono source placed in 3D plays with the engine's reverb on.
 */
@RunWith(AndroidJUnit4::class)
class OpenAlDeviceTest {
    private val logger = LoggerService()
    private lateinit var engine: AudioEngine

    @Before
    fun openDevice() {
        assertTrue("registered device", AudioDevices.default is AndroidAudioDevice)
        engine = AudioEngine(logger, AudioDevices.default)
        assertTrue("AudioEngine.init: ${logger.logs.joinToString { it.message }}", engine.init())
    }

    @After
    fun close() = engine.close()

    @Test
    fun spatialSource_withReverb_plays() {
        val al = engine.audioDevice
        assertTrue("ALC_EXT_EFX", engine.effects.isSupported)

        al.disableDistanceModel()
        al.setPosition(0f, 0f, 0f)
        al.setOrientation(floatArrayOf(0f, 0f, -1f), floatArrayOf(0f, 1f, 0f))
        engine.effects.setReverb(ReverbPreset.HALL.params)

        val buffer = al.genBuffer()
        al.bufferData(buffer, stereo = false, pcm = sine(RATE * 2), sampleRate = RATE)
        assertEquals(BufferInfo(RATE, RATE * 2L), al.info(buffer))

        val source = al.genSource()
        al.sourceInt(source, Al.BUFFER, buffer)
        al.source3f(source, Al.POSITION, 3f, 0f, -2f)
        al.sourceFloat(source, Al.GAIN, 0.5f)
        engine.effects.applySource(source, directGainHF = 0.6f, sendGain = 0.8f)
        al.play(source)
        assertEquals("AL error after setup", 0, OpenAlJni.alGetError())

        Thread.sleep(400)
        assertEquals(Al.PLAYING, al.getSourceInt(source, Al.SOURCE_STATE))
        val offset = al.getSourceInt(source, Al.SAMPLE_OFFSET)
        assertTrue("the mixer advanced the source: offset $offset", offset > 0)

        al.stop(source)
        engine.effects.release(source)
        al.deleteSource(source)
        al.deleteBuffer(buffer)
        assertEquals("AL error after teardown", 0, OpenAlJni.alGetError())
    }

    @Test
    fun setLoopPoints_onAStaticBuffer_isAccepted() {
        val al = engine.audioDevice
        val buffer = al.genBuffer()
        al.bufferData(buffer, stereo = true, pcm = sine(RATE), sampleRate = RATE)
        assertTrue(al.setLoopPoints(buffer, 100L, RATE / 4L))
        al.deleteBuffer(buffer)
    }

    private fun sine(samples: Int) =
        ShortArray(samples) { (sin(2 * PI * 440 * it / RATE) * Short.MAX_VALUE * 0.5).toInt().toShort() }

    private companion object {
        const val RATE = 44100
    }
}
