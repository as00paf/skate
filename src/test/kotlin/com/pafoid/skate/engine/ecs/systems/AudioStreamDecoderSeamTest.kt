package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.decode.AudioDecoder
import com.pafoid.skate.engine.assets.decode.DecodedAudio
import com.pafoid.skate.engine.assets.decode.PlatformDecoders
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.PcmStreamDecoder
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
import java.io.IOException
import kotlin.io.path.createTempDirectory

/** AUD-26: streamed sounds are opened through the platform's AudioDecoder (PlatformDecoders.audio.openStream). */
class AudioStreamDecoderSeamTest {

    /** A stream of [frames] frames of a constant sample. */
    private class FakeStream(override val channels: Int, override val sampleRate: Int, val frames: Int) : PcmStreamDecoder {
        var position = 0
        var rewinds = 0
        var closed = false

        override fun read(out: ShortArray): Int {
            val n = minOf(out.size / channels, frames - position)
            out.fill(100, 0, n * channels)
            position += n
            return n * channels
        }

        override fun rewind() { position = 0; rewinds++ }
        override fun close() { closed = true }
    }

    private class FakeDecoder : AudioDecoder {
        val opened = mutableListOf<Pair<String, Boolean>>()
        val streams = mutableListOf<FakeStream>()
        var fail = false
        override val extensions = setOf("ogg", "mp3", "wav")
        override fun decode(path: String): DecodedAudio = throw IOException("not used")
        override fun openStream(path: String, mono: Boolean): PcmStreamDecoder {
            opened += path to mono
            if (fail) throw IOException("cannot open '$path'")
            return FakeStream(if (mono) 1 else 2, 22050, frames = 22050).also { streams += it }
        }
    }

    private val decoder = FakeDecoder().also { PlatformDecoders.audio = it }
    private val al = FakeAudioBackend()
    private val logger = mockk<LoggerService>(relaxed = true)
    private val cameraManager = mockk<CameraManager>(relaxed = true).also {
        every { it.camera } returns CameraComponent()
        every { it.transform } returns Transform()
    }
    private val assets = mockk<AssetsManager>(relaxed = true)
    private val scene = Scene("aud26").apply { isRunning = true }
    private val system = AudioSystem(AudioEngine(logger, al.backend), logger, assets, cameraManager).also { it.init(scene) }

    private val dir = createTempDirectory("aud26").toFile()

    @AfterEach
    fun tearDown() {
        PlatformDecoders.reset()
        dir.deleteRecursively()
    }

    /** A clip file (its bytes are never read: the fake decoder makes the samples). */
    private fun clip(name: String) = File(dir, name).apply { writeBytes(ByteArray(1)) }.path

    private fun emitter(clip: String, is3D: Boolean, loops: Boolean = false): AudioComponent {
        val ac = AudioComponent(clip, is3D = is3D, loops = loops, bus = BusId.MUSIC, streamMode = StreamMode.ALWAYS)
        scene.addChild(GameObject("Emitter").addComponent(Transform()).addComponent(ac))
        return ac
    }

    @Test
    fun `a streamed sound is opened and decoded through the platform decoder`() {
        val clip = clip("theme.ogg")
        emitter(clip, is3D = false)
        system.update(1f / 60f)

        assertEquals(listOf(clip to false), decoder.opened)
        val source = al.playing.single()
        assertTrue(al.uploads.isNotEmpty(), "nothing streamed")
        assertTrue(al.uploads.all { it.sampleRate == 22050 && it.stereo })
        assertTrue(source.queued.isNotEmpty())
        verify(exactly = 0) { assets.getSound(any()) }
    }

    @Test
    fun `a positional stream asks the decoder for mono`() {
        val clip = clip("engine.mp3")
        emitter(clip, is3D = true)
        system.update(1f / 60f)

        assertEquals(listOf(clip to true), decoder.opened)
        assertTrue(al.uploads.isNotEmpty() && al.uploads.none { it.stereo })
    }

    @Test
    fun `a looping stream rewinds the decoder's stream at its end`() {
        emitter(clip("loop.ogg"), is3D = false, loops = true)
        repeat(120) {
            al.sources.keys.forEach(al::playQueued)
            system.update(1f / 60f)
        }
        assertTrue(decoder.streams.single().rewinds > 0, "the stream never looped")
    }

    @Test
    fun `stopping closes the decoder's stream`() {
        val ac = emitter(clip("theme.ogg"), is3D = false)
        system.update(1f / 60f)
        ac.stopPlayback()
        system.update(1f / 60f)
        assertTrue(decoder.streams.single().closed)
    }

    @Test
    fun `a stream the decoder cannot open is logged and plays nothing`() {
        decoder.fail = true
        emitter(clip("broken.ogg"), is3D = false)
        system.update(1f / 60f)

        assertTrue(al.sources.isEmpty(), "the source was not released")
        verify { logger.log(match { it.contains("Cannot play") && it.contains("broken.ogg") }, LogLevel.ERROR, any()) }
    }
}
