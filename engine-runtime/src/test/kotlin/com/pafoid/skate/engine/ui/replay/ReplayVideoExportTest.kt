package com.pafoid.skate.engine.ui.replay

import com.pafoid.skate.engine.assets.video.DesktopVideoStore
import com.pafoid.skate.engine.assets.video.VideoRequest
import com.pafoid.skate.engine.render.video.VideoPreset
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory

class ReplayVideoExportTest {
    private val dir = createTempDirectory("replay-video").toFile()
    private val disk = DirectDisk()
    private val passes = FakePasses()
    private val playback = recording(seconds = 10.0, from = 2.0).also { it.seek(9.0) }
    private var watched = true
    private var free = Long.MAX_VALUE
    private val logged = ArrayList<Throwable>()
    private val export = ReplayVideoExport(passes, { watched }, { _, e -> logged += e }, disk) { free }
    private val clip = ReplayClip(playback, start = 1.0, end = 3.0, scene = "Main", hud = true)

    init {
        export.store = store()
    }

    @AfterEach
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun store() = DesktopVideoStore("Game", File(dir, "videos"), File(dir, "cache"), usableSpace = { free })

    private fun files(): List<String> = dir.walk().filter(File::isFile).map(File::getName).toList()

    private fun runToEnd() {
        repeat(20) { if (export.isRunning) export.beforeFrame(0.016f) }
        assertFalse(export.isRunning)
    }

    private fun failure() = (export.state as ReplayVideoState.Failed).reason

    @Test
    fun Export_SavesTheClipWithItsSound_AndPutsThePlaybackBack() {
        export.start(clip, VideoPreset.SMOOTH)
        runToEnd()

        val saved = export.state as ReplayVideoState.Saved
        assertEquals(listOf(saved.video.name), files())
        assertTrue(File(saved.video.uri).isFile)
        val request = passes.requests.single()
        assertEquals(120, passes.frames.single())
        assertTrue(request.ui)
        assertTrue(request.video.audio?.name.orEmpty().endsWith(".wav"))
        assertEquals(9.0, playback.time, 1e-6)
        assertEquals(playback.startTime to playback.endTime, playback.inMark to playback.outMark)
        assertFalse(playback.playing)
    }

    @Test
    fun Export_WithoutRecordedSound_IsSilent() {
        passes.hasSound = false
        export.start(clip, VideoPreset.SHARE)
        runToEnd()
        assertNull(passes.requests.single().video.audio)
        assertTrue(export.state is ReplayVideoState.Saved)
    }

    @Test
    fun Frames_StandStillDuringAnExport_ExceptTheVideosOwn() {
        var nested = 0f
        passes.onStep = {
            assertTrue(export.isRendering)
            nested = export.beforeFrame(0.5f)
        }
        assertEquals(0.016f, export.beforeFrame(0.016f))
        export.start(clip, VideoPreset.SHARE)
        assertEquals(0f, export.beforeFrame(0.016f))
        assertEquals(0f, export.beforeFrame(0.016f))
        assertEquals(0.5f, nested)
        assertFalse(export.isRendering)
        runToEnd()
        assertEquals(0.016f, export.beforeFrame(0.016f))
    }

    @Test
    fun Progress_GrowsThroughTheStages() {
        val seen = ArrayList<ReplayVideoState.Running>()
        export.start(clip, VideoPreset.SHARE)
        while (export.isRunning) {
            seen += export.state as ReplayVideoState.Running
            export.beforeFrame(0f)
        }
        assertEquals(ReplayVideoStage.entries, seen.map { it.stage }.distinct())
        assertEquals(seen.map { it.progress }.sorted(), seen.map { it.progress })
    }

    @Test
    fun Cancel_InEveryStage_LeavesNothingBehind() {
        for (frames in 0..6) {
            export.start(clip, VideoPreset.SHARE)
            repeat(frames) { export.beforeFrame(0f) }
            export.cancel()
            assertFalse(export.isRunning, "after $frames frames")
            assertEquals(ReplayVideoState.Idle, export.state)
            assertEquals(emptyList<String>(), files(), "after $frames frames")
            assertEquals(9.0, playback.time, 1e-6)
        }
    }

    @Test
    fun Cancel_WhileTheFilesAreStillReserved_DeletesThemOnceTheyExist() {
        disk.held = true
        export.start(clip, VideoPreset.SHARE)
        export.beforeFrame(0f)
        export.cancel()
        disk.runAll()
        assertEquals(emptyList<String>(), files())
        assertTrue(passes.passes.isEmpty())
    }

    @Test
    fun Cancel_FromInsideAVideoFrame_StopsAfterThatSlice() {
        passes.onStep = { export.cancel() }
        export.start(clip, VideoPreset.SHARE)
        runToEnd()
        assertEquals(ReplayVideoState.Idle, export.state)
        assertTrue(passes.passes.single().cancelled)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun FullDisk_IsReportedWithTheSpaceNeeded() {
        free = 5_000_000
        export.start(clip, VideoPreset.SHARE)
        runToEnd()
        val reason = failure() as ReplayVideoFailure.NotEnoughSpace
        assertEquals(5_000_000L, reason.freeBytes)
        assertEquals(passes.estimate * 3 / 2 + 2 * 192_000, reason.neededBytes, "the encoder's estimate and the sound")
        assertEquals(emptyList<String>(), files())
        assertEquals(1, logged.size)
    }

    @Test
    fun DiskThatFillsUpWhileWriting_IsReportedAsFull_AndDeletesTheFile() {
        passes.onStep = {
            if (passes.passes.size == 2) throw IOException("no space left")
            free = 1000
        }
        export.start(clip, VideoPreset.SHARE)
        runToEnd()
        assertEquals(ReplayVideoFailure.DiskFull, failure())
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun AnyOtherFailure_IsReported_AndTheNextExportWorks() {
        passes.onStep = { error("the GPU went away") }
        export.start(clip, VideoPreset.SHARE)
        runToEnd()
        assertEquals(ReplayVideoFailure.Other, failure())
        assertEquals(emptyList<String>(), files())

        passes.onStep = {}
        export.start(clip, VideoPreset.SHARE)
        runToEnd()
        assertTrue(export.state is ReplayVideoState.Saved)
    }

    @Test
    fun EncoderThatCannotBeMade_FailsTheExport() {
        passes.encoderFailure = IOException("no encoder")
        export.start(clip, VideoPreset.SHARE)
        runToEnd()
        assertEquals(ReplayVideoFailure.Other, failure())
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun LeavingTheReplay_CancelsTheExport() {
        export.start(clip, VideoPreset.SHARE)
        repeat(4) { export.beforeFrame(0f) }
        watched = false
        export.beforeFrame(0f)
        assertFalse(export.isRunning)
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun ClosingTheGame_DuringAnExport_LeavesNothingBehind() {
        export.start(clip, VideoPreset.SHARE)
        repeat(4) { export.beforeFrame(0f) }
        assertTrue(files().isNotEmpty())
        disk.held = true
        export.close()
        assertEquals(emptyList<String>(), files())
        assertTrue(passes.passes.last().cancelled)
    }

    @Test
    fun GameStart_DeletesWhatACrashedExportLeft() {
        val left = store().begin(VideoRequest("Main", "avi", VideoPreset.SHARE, 30))
        val name = left.file.name
        left.close()
        val crashed = File(dir, "videos/Game/$name").apply { writeText("half a video") }
        export.store = store()
        assertFalse(crashed.exists())
    }

    @Test
    fun Availability_NeedsAStoreAndAWorkingRenderer() {
        assertTrue(export.isAvailable)
        passes.isAvailable = false
        assertFalse(export.isAvailable)
        passes.isAvailable = true
        export.store = null
        assertFalse(export.isAvailable)
    }
}
