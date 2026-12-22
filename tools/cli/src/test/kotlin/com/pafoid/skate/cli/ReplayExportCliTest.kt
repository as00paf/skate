package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.CaptureOutcome
import com.pafoid.skate.editor.operations.CaptureRequest
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.RenderHost
import com.pafoid.skate.editor.operations.ReplayPhase
import com.pafoid.skate.editor.operations.ReplayProgress
import com.pafoid.skate.editor.operations.ReplayVideoOutcome
import com.pafoid.skate.editor.operations.ReplayVideoRequest
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.headlessEditorSession
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ReplayExportCliTest {
    private val dir: File = Files.createTempDirectory("skate-cli-replay").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private val log = mutableListOf<String>()
    private var display = true

    private val host = object : RenderHost {
        override fun capture(request: CaptureRequest): CaptureOutcome = error("not a capture")

        override fun exportReplay(request: ReplayVideoRequest, progress: ReplayProgress): ReplayVideoOutcome {
            if (!display) throw OpFailure("${RenderHost.NO_DISPLAY}: no window")
            request.video.file.writeBytes(byteArrayOf(1))
            progress.report(ReplayPhase.VIDEO, 30, 30)
            val run = ScenePlayer.Run(request.frames, 1.0, emptyList())
            return ReplayVideoOutcome(run, request.video.file, request.range, 30, emptyList(), emptyList())
        }

        override fun close() = Unit
    }

    private val runner = OperationRunner(
        out = { out += it },
        err = { err += it },
        log = { log += it },
        openSession = { headlessEditorSession(it, { host }) { text, _ -> log += text } },
    )

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun run(vararg options: String): Int {
        val project = File(dir, "Take").takeIf { it.exists() } ?: TestProjects.create("Take", dir)
        val line = listOf("op", "replay.export", project.path) + options
        val args = CliArguments.parse(line) as CliCommand.Op
        return runner.run(args.id, args.project, args.args, args.dryRun)
    }

    @Test
    fun Export_PrintsTheVideo_AndItsProgressOnTheLog() {
        assertEquals(0, run("--seconds", "1", "--preset", "small", "--out", "Videos/take.avi"), err.joinToString())
        val result = Json.parseToJsonElement(out.single()).jsonObject
        assertEquals("Videos/take.avi", result.getValue("video").jsonPrimitive.content)
        assertEquals("1280", result.getValue("width").jsonPrimitive.content)
        assertTrue(log.any { "Replay export, video: 100 % (30 of 30 frames)" in it }, "$log")
    }

    @Test
    fun Export_WithoutAGpuOrAnOutputFile_ExitsNonZeroAndSaysWhy() {
        val missing = assertFailsWith<CliParseException> { run("--seconds", "1") }
        assertTrue("--out" in missing.message.orEmpty(), missing.message)
        display = false
        assertEquals(1, run("--seconds", "1", "--out", "take.avi"))
        assertTrue(err.any { "needs a GPU and a desktop session" in it }, "$err")
    }
}
