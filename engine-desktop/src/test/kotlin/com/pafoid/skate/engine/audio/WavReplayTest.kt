package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.loaders.SoundLoader
import com.pafoid.skate.engine.audio.replay.AudioExportRequest
import com.pafoid.skate.engine.audio.replay.LoopbackAudioDevice
import com.pafoid.skate.engine.audio.replay.OfflineAudioMixer
import com.pafoid.skate.engine.audio.replay.ReplayAudioExporter
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.replay.ReplayBuffer
import com.pafoid.skate.engine.ecs.replay.ReplayPlayback
import com.pafoid.skate.engine.ecs.systems.AudioSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.math.sqrt

private const val RATE = 48_000
private const val FPS = 30
private const val FRAMES = 15

/** A scene's WAV sounds, recorded, replayed and exported on the real OpenAL Soft loopback device. */
class WavReplayTest {
    @TempDir
    lateinit var dir: File

    private val logger = mockk<LoggerService>(relaxed = true)
    private val device = LwjglAudioDevice()
    private val loader = SoundLoader(logger, device)
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.getSound(any()) } answers { loader.load(firstArg()) }
    }
    private val cameras = mockk<CameraManager>(relaxed = true).also {
        every { it.camera } returns CameraComponent()
        every { it.transform } returns Transform()
    }

    @Test
    fun a16BitMonoWav_IsHeardInTheReplayAndTheExport() = assertHeard("assets/Sounds/Water/stroke_01.wav")

    @Test
    fun a24BitStereoWav_IsHeardInTheReplayAndTheExport() = assertHeard(bundled(bits = 24))

    @Test
    fun aFloatWav_IsHeardInTheReplayAndTheExport() = assertHeard("assets/Sounds/Skate/ollie_fast0.wav")

    private fun assertHeard(clip: String) {
        assumeTrue(runCatching { device.isLoopbackSupported() }.getOrDefault(false), "no OpenAL loopback here")
        val engine = AudioEngine(logger, LoopbackAudioDevice(device, RATE))
        val scene = Scene("wav").apply { isRunning = true }
        val system = AudioSystem(engine, logger, assets, cameras).also { it.init(scene) }
        try {
            val sound = AudioComponent(clip, is3D = false, loops = true, volume = 1f)
            scene.addChild(GameObject("emitter").addComponent(Transform()).addComponent(sound))
            val buffer = ReplayBuffer(FRAMES * 2, listOf(system.replayTrack))
            val live = render(engine) {
                system.update(1f / FPS)
                buffer.record(scene, it.toDouble() / FPS)
            }
            val playback = ReplayPlayback(buffer).also { scene.replay = it }
            val replayed = render(engine) {
                playback.advance(1f / FPS)
                playback.apply(scene)
                system.update(1f / FPS)
            }
            assertEquals(1, system.replayTrack.current.count)
            val exported = export(buffer, system)
            assertTrue(live > AUDIBLE, "live $live")
            assertTrue(replayed > live / 2, "replayed $replayed, live $live")
            assertTrue(exported > live / 2, "exported $exported, live $live")
            verify(exactly = 0) { logger.log(match { it.contains("ReplayVoicePlayer") }, any(), any()) }
        } finally {
            engine.close()
        }
    }

    private fun render(engine: AudioEngine, step: (Int) -> Unit): Double {
        val block = FloatArray(RATE / FPS * 2)
        val heard = (0 until FRAMES).flatMap {
            step(it)
            engine.ensureContextCurrent()
            device.renderSamples(engine.getDevice(), block, RATE / FPS)
            block.toList()
        }
        return rms(heard)
    }

    private fun export(buffer: ReplayBuffer, system: AudioSystem): Double {
        val wav = File(dir, "sound.wav")
        OfflineAudioMixer(device, logger, RATE).use { mixer ->
            val request = AudioExportRequest(buffer, system.replayTrack, 0.0, FRAMES - 1, FPS, wav)
            ReplayAudioExporter.on(mixer).export(request)
        }
        return WavDecoder(wav).use { decoder ->
            val out = ShortArray(RATE * 2)
            rms(out.take(decoder.read(out)).map { it / Short.MAX_VALUE.toFloat() })
        }
    }

    private fun rms(samples: List<Float>) = sqrt(samples.sumOf { it.toDouble() * it } / samples.size)

    private fun bundled(bits: Int): String = File("assets/Sounds").walk()
        .filter { it.extension == "wav" }
        .sortedBy { it.path }
        .first { it.readBytes().let { b -> b[34].toInt() == bits && b[22].toInt() == 2 } }
        .path

    private companion object {
        const val AUDIBLE = 1e-3
    }
}
