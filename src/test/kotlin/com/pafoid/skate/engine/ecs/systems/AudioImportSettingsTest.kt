package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.BufferInfo
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.SoundImportSettings
import com.pafoid.skate.engine.audio.StreamMode
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/** AUD-14: a sound's import settings (stream mode, loop points) apply when it plays. */
class AudioImportSettingsTest {

    private val dir = createTempDirectory("aud14").toFile()
    private val clip = File(dir, "loop.ogg").apply { writeBytes(ByteArray(1)) }.path
    private val al = FakeAudioBackend().apply { bufferInfo[BUFFER] = BufferInfo(sampleRate = 100, frames = 1000) }
    private val logger = mockk<LoggerService>(relaxed = true)
    private val cameraManager = mockk<CameraManager>(relaxed = true).also {
        every { it.camera } returns CameraComponent()
        every { it.transform } returns Transform()
    }
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.getSound(any()) } answers { SoundBuffer(firstArg()).apply { bufferId = BUFFER } }
    }
    private var settings = SoundImportSettings()
    private val scene = Scene("aud14").apply { isRunning = true }
    private val system = AudioSystem(AudioEngine(logger, al.backend), logger, assets, cameraManager, soundSettings = { settings })
        .also { it.init(scene) }

    @AfterEach
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun emitter(streamMode: StreamMode = StreamMode.NEVER, bus: BusId = BusId.SFX): AudioComponent {
        val ac = AudioComponent(clip, is3D = false, loops = true, bus = bus, streamMode = streamMode)
        scene.addChild(GameObject("Emitter").addComponent(Transform()).addComponent(ac))
        return ac
    }

    private fun restart(ac: AudioComponent) {
        ac.stopPlayback()
        system.update(1f / 60f)
        ac.play()
        system.update(1f / 60f)
    }

    @Test
    fun `loop points from the settings are set on the buffer of a looping sound`() {
        settings = SoundImportSettings(loopStart = 1f, loopEnd = 5f)
        emitter()
        system.update(1f / 60f)
        assertEquals(100L to 500L, al.loopPoints[BUFFER])
        assertTrue(al.playing.single().looping)
    }

    @Test
    fun `a changed or removed loop region applies on the next play`() {
        settings = SoundImportSettings(loopStart = 1f, loopEnd = 5f)
        val ac = emitter()
        system.update(1f / 60f)

        settings = SoundImportSettings(loopStart = 2f)
        restart(ac)
        assertEquals(200L to 1000L, al.loopPoints[BUFFER])

        settings = SoundImportSettings()
        restart(ac)
        assertEquals(0L to 1000L, al.loopPoints[BUFFER]) // the whole buffer loops again
    }

    @Test
    fun `a buffer never given loop points is left alone`() {
        emitter()
        system.update(1f / 60f)
        assertTrue(al.loopPoints.isEmpty())
    }

    @Test
    fun `unsupported loop points are warned about once and the sound still plays`() {
        al.loopPointsSupported = false
        settings = SoundImportSettings(loopStart = 1f)
        val ac = emitter()
        system.update(1f / 60f)
        restart(ac)
        assertEquals(1, al.playing.size)
        verify(exactly = 1) { logger.log(match { it.contains("Loop points not applied") }, LogLevel.WARN, any()) }
    }

    @Test
    fun `on AUTO the import stream mode decides`() {
        // A music-bus OGG would stream on AUTO; the import setting loads it into memory instead.
        settings = SoundImportSettings(streamMode = StreamMode.NEVER)
        emitter(streamMode = StreamMode.AUTO, bus = BusId.MUSIC)
        system.update(1f / 60f)
        verify { assets.getSound(clip) }
        assertEquals(BUFFER, al.playing.single().buffer)
    }

    @Test
    fun `the component's own stream mode wins over the import setting`() {
        settings = SoundImportSettings(streamMode = StreamMode.ALWAYS)
        emitter(streamMode = StreamMode.NEVER)
        system.update(1f / 60f)
        assertEquals(BUFFER, al.playing.single().buffer)
    }

    private companion object {
        const val BUFFER = 22
    }
}
