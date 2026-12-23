package com.pafoid.skate.engine.audio.replay

import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.SoundImportSettings
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.replay.ReplayBuffer
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.io.path.createTempDirectory
import kotlin.math.abs

/** Pass 1 of the replay export: the replay's audio rendered offline on the export grid. */
class ReplayAudioExporterTest {
    private val dir = createTempDirectory("replay-audio").toFile()
    private val logger = mockk<LoggerService>(relaxed = true)
    private val al = FakeAudioBackend().apply { loopbackSupported = true }
    private val scene = Scene("export")

    /** One looping voice at gain 0.5 for the whole recording. */
    private val track = AudioReplayTrack({ frame: AudioReplayFrame, _: (GameObject) -> Int ->
        checkNotNull(frame.add()).apply {
            id = 1
            clip = "loop.ogg"
            looping = true
            gain = 0.5f
        }
    })
    private val buffer = ReplayBuffer(200, listOf(track))
    private val mixer = OfflineAudioMixer(al.backend, logger)
    private val exporter = ReplayAudioExporter(
        mixer,
        ReplayVoicePlayer(mixer.engine, logger, decoders = { _, _ -> RampDecoder(1_000_000) }) {
            SoundImportSettings()
        },
    )

    init {
        repeat(150) { buffer.record(scene, it / 30.0) }
    }

    @AfterEach
    fun tearDown() {
        mixer.close()
        dir.deleteRecursively()
    }

    private fun wav() = File(dir, "pass1.wav")

    private fun firstSample(file: File): Short =
        ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN).getShort(44)

    private fun request(inTime: Double, frames: Int, fps: Int) =
        AudioExportRequest(buffer, track, inTime, frames, fps, wav())

    @Test
    fun oneSecondAt30Fps_IsExactlyOneSecondOfAudio() {
        val result = exporter.export(request(inTime = 0.5, frames = 30, fps = 30))
        assertFalse(result.cancelled)
        assertEquals(48_000L, result.samples)
        assertEquals(48_000L, al.renderedFrames)
        assertEquals(44L + 48_000 * 4, wav().length())
        assertEquals((0.5f * Short.MAX_VALUE).toInt().toShort(), firstSample(wav()))
    }

    @Test
    fun audioLength_MatchesTheVideoWithinOneFrame() {
        for ((frames, fps) in listOf(37 to 60, 91 to 30, 1 to 24)) {
            val result = exporter.export(request(0.0, frames, fps))
            val video = frames.toDouble() / fps
            assertTrue(abs(result.seconds - video) < 1.0 / fps, "$frames frames at $fps fps: ${result.seconds} s")
            assertEquals(frames.toLong() * 48_000 / fps, result.samples)
        }
    }

    @Test
    fun theLiveOutput_IsMutedWhileExporting() {
        val live = FakeAudioBackend()
        val liveEngine = AudioEngine(logger, live.backend).apply { init() }
        val gains = mutableListOf<Float>()
        exporter.export(request(0.0, 10, 30), liveEngine) { _, _ ->
            gains += live.listenerGain
            true
        }
        assertEquals(setOf(0f), gains.toSet())
        assertEquals(1f, live.listenerGain)
        assertFalse(liveEngine.isOutputMuted)
    }

    @Test
    fun rendering_RunsOnTheLoopbackContext_AndPutsTheLiveOneBack() {
        val liveEngine = AudioEngine(logger, al.backend).apply { init() }
        val liveContext = al.alc.currentContext()
        exporter.export(request(0.0, 5, 30), liveEngine)
        assertEquals(setOf(FakeAudioBackend.LOOPBACK_CONTEXT), al.renderContexts.toSet())
        assertEquals(liveContext, al.alc.currentContext())
    }

    @Test
    fun cancelling_DeletesTheWav() {
        val result = exporter.export(request(0.0, 30, 30)) { done, _ -> done < 3 }
        assertTrue(result.cancelled)
        assertFalse(wav().exists())
        assertEquals(3L * 1600, result.samples)
    }

    @Test
    fun steppedExport_WritesTheSameWav_AndHoldsTheMuteUntilItIsFinished() {
        val live = AudioEngine(logger, FakeAudioBackend().backend).apply { init() }
        val whole = exporter.export(request(0.0, 30, 30)).file.readBytes()
        val export = exporter.start(request(0.0, 30, 30), live)
        var steps = 1
        while (export.step(0)) steps++
        assertEquals(30, steps)
        assertTrue(live.isOutputMuted)
        assertFalse(export.finish().cancelled)
        assertFalse(live.isOutputMuted)
        assertTrue(whole.contentEquals(wav().readBytes()))
    }

    @Test
    fun steppedExport_ClosedEarly_DeletesTheWav() {
        val export = exporter.start(request(0.0, 30, 30))
        export.step(0)
        export.close()
        assertFalse(wav().exists())
        assertTrue(al.sources.isEmpty())
    }

    @Test
    fun withoutLoopback_TheWavIsSilenceOfTheRightLength() {
        al.loopbackSupported = false
        val result = exporter.export(request(0.0, 30, 30))
        assertEquals(48_000L, result.samples)
        assertEquals(0.toShort(), firstSample(wav()))
        assertEquals(0L, al.renderedFrames)
    }

    @Test
    fun theReplayVoices_AreGoneAfterTheExport() {
        exporter.export(request(0.0, 10, 30))
        assertTrue(al.sources.isEmpty())
    }
}
