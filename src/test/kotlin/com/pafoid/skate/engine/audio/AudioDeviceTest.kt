package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.assets.loaders.SoundLoader
import com.pafoid.skate.engine.core.LoggerService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.openal.AL10
import java.io.File
import java.nio.ByteBuffer

/** AUD-25 (TLG-12 §6 slice 4): every AL, ALC and EFX call goes through AudioDevice. */
class AudioDeviceTest {
    private val logger = mockk<LoggerService>(relaxed = true)
    private val engineRoot = File("src/main/kotlin/com/pafoid/skate/engine")

    @Test
    fun alConstants_MatchOpenAl() {
        val expected = mapOf(
            Al.FALSE to AL10.AL_FALSE, Al.TRUE to AL10.AL_TRUE, Al.SOURCE_RELATIVE to AL10.AL_SOURCE_RELATIVE,
            Al.PITCH to AL10.AL_PITCH, Al.POSITION to AL10.AL_POSITION, Al.VELOCITY to AL10.AL_VELOCITY,
            Al.LOOPING to AL10.AL_LOOPING, Al.BUFFER to AL10.AL_BUFFER, Al.GAIN to AL10.AL_GAIN,
            Al.SOURCE_STATE to AL10.AL_SOURCE_STATE, Al.INITIAL to AL10.AL_INITIAL, Al.PLAYING to AL10.AL_PLAYING,
            Al.PAUSED to AL10.AL_PAUSED, Al.STOPPED to AL10.AL_STOPPED, Al.BUFFERS_QUEUED to AL10.AL_BUFFERS_QUEUED,
            Al.BUFFERS_PROCESSED to AL10.AL_BUFFERS_PROCESSED, Al.FORMAT_MONO8 to AL10.AL_FORMAT_MONO8,
            Al.FORMAT_MONO16 to AL10.AL_FORMAT_MONO16, Al.FORMAT_STEREO8 to AL10.AL_FORMAT_STEREO8,
            Al.FORMAT_STEREO16 to AL10.AL_FORMAT_STEREO16,
        )
        expected.forEach { (ours, openAl) -> assertEquals(openAl, ours) }
    }

    @Test
    fun default_IsTheRegisteredLwjglDevice() {
        assertTrue(AudioDevices.select(AudioDeviceTest::class.java.classLoader) is LwjglAudioDevice)
    }

    @Test
    fun select_NoRegisteredDevice_IsSilent() {
        val empty = object : ClassLoader(null) {}
        assertSame(SilentAudioDevice, AudioDevices.select(empty))
    }

    @Test
    fun silentDevice_EngineDoesNotStart_AndStaysUsable() {
        AudioEngine(logger, SilentAudioDevice).use { engine ->
            assertFalse(engine.init())
            engine.createSource(looping = false, relative = false).use { assertFalse(it.isPlaying()) }
        }
    }

    @Test
    fun engine_CallsReachTheGivenDevice() {
        val device = mockk<AudioDevice>(relaxed = true)
        every { device.openDevice() } returns 1L
        every { device.createContext(1L) } returns 2L
        AudioEngine(logger, device).use { engine ->
            assertTrue(engine.init())
            engine.configureSpatial()
            engine.setListenerPosition(1f, 2f, 3f)
            engine.createSource(looping = true, relative = false).close()
        }
        verify { device.makeCurrent(2L) }
        verify { device.disableDistanceModel() }
        verify { device.setPosition(1f, 2f, 3f) }
        verify { device.sourceInt(any(), Al.LOOPING, Al.TRUE) }
        verify { device.deleteSource(any()) }
        verify { device.closeDevice(1L) }
    }

    @Test
    fun soundLoader_UploadsAndDeletesThroughTheDevice() {
        val device = mockk<AudioDevice>(relaxed = true)
        every { device.genBuffer() } returns 7
        val loader = SoundLoader(logger, device)
        val sound = loader.load(File("assets/Sounds/Swim/gasp_01.wav").path)
        assertEquals(7, sound.bufferId)
        verify { device.bufferData(7, Al.FORMAT_MONO16, any<ByteBuffer>(), any()) }
        loader.delete(sound)
        verify { device.deleteBuffer(7) }
    }

    @Test
    fun audioRuntime_OpenAlOnlyInLwjglAudioDevice() {
        val files = File(engineRoot, "audio").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() +
            listOf(
                "ecs/systems/AudioSystem.kt", "ecs/components/AudioComponent.kt", "events/AudioEvents.kt",
                "assets/data/SoundSource.kt", "assets/loaders/SoundLoader.kt",
            ).map { File(engineRoot, it) }
        assertTrue(files.size > 5, "audio sources not found from ${File(".").absolutePath}")
        val offenders = files.filter { it.name != "LwjglAudioDevice.kt" && it.readText().contains("org.lwjgl.openal") }
            .map { it.relativeTo(engineRoot).invariantSeparatorsPath }
        assertTrue(offenders.isEmpty(), "call OpenAL through AudioDevice: $offenders")
    }
}
