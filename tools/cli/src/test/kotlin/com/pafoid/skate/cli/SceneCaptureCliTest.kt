package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.CaptureOutcome
import com.pafoid.skate.editor.operations.CaptureRequest
import com.pafoid.skate.editor.operations.FfmpegEncoder
import com.pafoid.skate.editor.operations.RenderHost
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.VideoEncoder
import com.pafoid.skate.editor.operations.headlessEditorSession
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** `skate op scene.capture` (a pixel operation, on a fake render host here) and `skate run --input`. */
class SceneCaptureCliTest {
    private val dir: File = Files.createTempDirectory("skate-cli-capture").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private var errors = emptyList<String>()
    private val requests = ArrayList<CaptureRequest>()

    private val host = object : RenderHost {
        override fun capture(request: CaptureRequest): CaptureOutcome {
            requests += request
            val shots = request.shots.mapIndexed { i, f -> CaptureOutcome.Shot(f, request.shotFile(i, f).apply { parentFile.mkdirs(); writeBytes(byteArrayOf(1)) }) }
            return CaptureOutcome(shots, null, ScenePlayer.Run(request.lastFrame, 1.0, emptyList()), errors, emptyList())
        }

        override fun close() = Unit
    }

    /** An ffmpeg that writes a one-byte mp4; null: not on the PATH. */
    private var ffmpeg: File? = File("ffmpeg")
    private val encoder = object : VideoEncoder {
        override fun unavailable(): String? = if (ffmpeg == null) FfmpegEncoder.NO_FFMPEG else null

        override fun encode(framesDir: File, pattern: String, fps: Int, video: File) = video.writeBytes(byteArrayOf(1))
    }

    private val runner = OperationRunner(
        out = { out += it },
        err = { err += it },
        log = {},
        openSession = { headlessEditorSession(it, { host }) { _, _ -> }.also { s -> s.videoEncoder = encoder } },
    )

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    @Test
    fun Capture_PrintsTheShotsPaths_AndExitsNonZeroWhenErrorsWereLogged() {
        val project = TestProjects.create("Shots", dir).path
        val args = CliArguments.parse(listOf("op", "scene.capture", project, "--at", "0,3", "--width", "64", "--height", "32")) as CliCommand.Op
        assertEquals(0, runner.run(args.id, args.project, args.args, args.dryRun), err.joinToString())
        val result = Json.parseToJsonElement(out.first()).jsonObject
        assertEquals(listOf("0", "3"), result["shots"]!!.jsonArray.map { it.jsonObject["frame"]!!.jsonPrimitive.content })
        assertTrue(result["shots"]!!.jsonArray.all { it.jsonObject["path"]!!.jsonPrimitive.content.startsWith("Captures/capture/") }, "$result")
        assertEquals(64 to 32, requests.single().width to requests.single().height)
        assertTrue(out.none { "saved" in it }, "a capture leaves nothing to save")

        errors = listOf("Script error")
        out.clear()
        assertEquals(1, runner.run(args.id, args.project, args.args, args.dryRun))
        assertTrue(out.single().contains("Script error"), "the result is still printed")
        assertTrue(err.any { "errors were logged" in it }, err.joinToString())
    }

    @Test
    fun Record_PrintsTheVideo_OrWhyThereIsNone() {
        val project = TestProjects.create("Clip", dir).path
        val args = CliArguments.parse(listOf("op", "scene.record", project, "--frames", "6", "--fps", "30", "--sheet", "0")) as CliCommand.Op
        assertEquals(0, runner.run(args.id, args.project, args.args, args.dryRun), err.joinToString())
        val encoded = Json.parseToJsonElement(out.first()).jsonObject
        assertTrue(encoded["video"]!!.jsonPrimitive.content.startsWith("Captures/record/"), "$encoded")
        assertEquals(listOf(0, 2, 4, 6), requests.last().shots)

        ffmpeg = null
        out.clear()
        assertEquals(0, runner.run(args.id, args.project, args.args, args.dryRun), "no ffmpeg is not a failure: ${err.joinToString()}")
        val frames = Json.parseToJsonElement(out.first()).jsonObject
        assertTrue("mp4 needs ffmpeg" in frames["videoNote"]!!.jsonPrimitive.content, "$frames")
        assertEquals("4", frames["frames"]!!.jsonObject["count"]!!.jsonPrimitive.content)
    }

    @Test
    fun Ops_MarksPixelOperations() {
        assertEquals(0, runner.list("scene"))
        assertTrue(out.any { it.startsWith("scene.capture  [file, needs display]") }, out.joinToString("\n"))
        assertTrue(out.any { it.startsWith("scene.record  [file, needs display]") }, out.joinToString("\n"))
        assertTrue(out.any { it.startsWith("scene.run  [query]") })
    }

    @Test
    fun Run_PassesTheInputTimeline() {
        val command = CliArguments.parse(listOf("run", "P", "--input", "moves.jsonl")) as CliCommand.Run
        assertEquals("moves.jsonl", command.input)
        assertEquals("moves.jsonl", command.operationCall()!!.args["input"]!!.jsonPrimitive.content)
        assertEquals(null, (CliArguments.parse(listOf("run", "P")) as CliCommand.Run).operationCall()!!.args["input"])
    }
}
