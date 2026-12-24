package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.capture.CaptureImages
import com.pafoid.skate.engine.launcher.GameAutomationConfig
import com.pafoid.skate.engine.render.capture.CapturedFrame
import com.pafoid.skate.engine.render.capture.RunCapture
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

/**
 * `project.play` on a headless session whose game player is a fake that acts as the game would: it reads the
 * automation file and the capture variables, then writes the log, frame times, shots and video frames.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PlayOpsTest {
    private val dir = createTempDirectory("skate-play-op").toFile()

    /** What the next run does. */
    private class Game {
        var readsAutomation = true
        var exitCode: Int? = 0
        var log = """{"t": 0.1, "level": "INFO", "source": "game", "message": "started"}"""
        var stderr = ""
        var videoFrameMs = listOf(0L, 40L, 90L)

        /** The track file the game writes when asked for one; null: none (an older build, an early exit). */
        var tracked: String? = null
    }

    private class FakePlayer(val game: () -> Game) : GamePlayer {
        val requests = ArrayList<PlayRequest>()
        val automations = ArrayList<JsonObject>()
        val sheets = ArrayList<List<SheetCell>>()

        override fun play(request: PlayRequest): PlayEnd {
            requests += request
            val g = game()
            val automationFile = File(request.environment.getValue(GameAutomationConfig.ENV))
            val automation = Json.parseToJsonElement(automationFile.readText()).jsonObject
            automations += automation
            request.stderr.writeText(g.stderr)
            request.stdout.writeText("stdout")
            if (g.readsAutomation) {
                File(automation.getValue("logFile").jsonPrimitive.content).writeText(g.log)
                File(automation.getValue("frameTimesFile").jsonPrimitive.content)
                    .writeText("0\n" + "16.6\n".repeat(99) + "33.3\n")
                val trackFile = automation["trackFile"]?.jsonPrimitive?.content
                if (trackFile != null) g.tracked?.let { File(trackFile).writeText(it) }
            }
            request.environment[RunCapture.ENV_DIR]?.let { capture ->
                val frame = CapturedFrame(4, 2, ByteArray(4 * 2 * 4) { 0x40 })
                request.environment[RunCapture.ENV_SHOTS]?.split(',')?.forEach { CaptureImages.writePng(frame, File(capture, "shot-${it}s.png")) }
                if (request.environment[RunCapture.ENV_FPS] != null) {
                    g.videoFrameMs.forEach { ms -> File(capture, "frames/frame-%07d.jpg".format(ms)).apply { parentFile.mkdirs() }.writeText("$ms") }
                }
            }
            val timedOut = g.exitCode == null
            return PlayEnd(g.exitCode, timedOut, if (timedOut) request.timeoutSeconds else 1.0)
        }

        override fun writeSheet(cells: List<SheetCell>, out: File): Boolean {
            sheets += cells
            out.writeBytes(byteArrayOf(1))
            return true
        }
    }

    private class FakeEncoder : VideoEncoder {
        var missing = false
        val calls = ArrayList<Pair<File, Int>>()
        override fun unavailable(): String? = if (missing) FfmpegEncoder.NO_FFMPEG else null
        override fun encode(framesDir: File, pattern: String, fps: Int, video: File) {
            assertEquals(PlayCaptures.SEQUENCE_PATTERN, pattern)
            calls += framesDir to framesDir.listFiles().orFail().size
            video.writeBytes(byteArrayOf(1))
        }
    }

    private var game = Game()
    private val player = FakePlayer { game }
    private val encoder = FakeEncoder()
    private val session = emptyHeadlessEditorSession({ error("no render host") }) { _, _ -> }.also {
        it.gamePlayer = player
        it.videoEncoder = encoder
    }
    private val build = File(dir, "Build").apply { mkdirs(); File(this, GameBuilds.GAME_JAR).writeText("jar") }

    init {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "Played")
            put("folder", dir.path)
            put("template", EmptyTemplate.ID)
            put("copyEngineDefaults", false)
        })
        check(created is OpResult.Ok) { "$created" }
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun play(vararg pairs: Pair<String, Any>): OpResult = PlayOps.play.invoke(session, buildJsonObject {
        put("build", build.path)
        pairs.forEach { (k, v) ->
            when (v) {
                is String -> put(k, v)
                is Int -> put(k, v)
                is Double -> put(k, v)
                is Boolean -> put(k, v)
                else -> error("$v")
            }
        }
    })

    private fun ok(vararg pairs: Pair<String, Any>): OpResult.Ok = play(*pairs).let { assertTrue(it is OpResult.Ok, "$it"); it as OpResult.Ok }

    private fun failure(vararg pairs: Pair<String, Any>): String = play(*pairs).let { assertTrue(it is OpResult.Failed, "$it"); (it as OpResult.Failed).message }

    @Test
    fun Play_IsAFileOperationThatNeedsADisplay() {
        assertTrue(EditorOperations.find("project.play") === PlayOps.play)
        assertTrue(PlayOps.play.needsDisplay)
        assertEquals(OpKind.FILE, PlayOps.play.kind)
    }

    @Test
    fun Play_RunsTheBuild_WithTheAutomationFile_AndReportsTheRun() {
        game = Game()
        val result = ok("seconds" to 12.0, "window" to "hidden", "width" to 640, "height" to 360, "input" to """[{"t": 1, "action": "Hop42", "tap": true}]""")
        val request = player.requests.last()
        assertEquals(listOf("-jar", File(build, GameBuilds.GAME_JAR).absolutePath), request.launch.command.drop(1))
        assertEquals(12.0 + PlayOps.STARTUP_GRACE_SECONDS, request.timeoutSeconds)
        assertEquals(12.0 + PlayOps.NO_AUTOMATION_GRACE_SECONDS, request.noAckTimeoutSeconds)
        assertNull(request.environment[RunCapture.ENV_DIR], "no capture asked for, no capture variables")
        val automation = player.automations.last()
        assertEquals("12.0", automation.getValue("seconds").jsonPrimitive.content)
        assertEquals("hidden", automation.getValue("window").jsonPrimitive.content)
        assertEquals(JsonNull, automation["scene"], "no scene given: the game's default")
        assertEquals(
            "Hop42",
            automation.getValue("input").jsonArray.single().jsonObject.getValue("action").jsonPrimitive.content,
        )
        assertEquals(
            request.ackFile.orFail().absolutePath,
            automation.getValue("logFile").jsonPrimitive.content,
            "the log is the acknowledgement",
        )
        val saves = File(automation.getValue("savesDir").jsonPrimitive.content)
        val outDir = request.ackFile.orFail().parentFile
        assertEquals(RunSaves.playDir(outDir).absoluteFile, saves.absoluteFile, "saves in the output folder")

        val data = result.data.jsonObject
        assertEquals("ok", data.getValue("exit").jsonPrimitive.content)
        assertEquals(0, data.getValue("exitCode").jsonPrimitive.int)
        assertEquals(JsonNull, data["crash"])
        assertEquals(100, data.getValue("frames").jsonPrimitive.int)
        assertEquals(30.0, data.getValue("fps").jsonObject.getValue("low1").jsonPrimitive.double)
        assertTrue(data.getValue("automationRead").jsonPrimitive.content.toBoolean())
        assertEquals(
            listOf("Hop42"),
            data.getValue("unknownActions").jsonArray.map { it.jsonPrimitive.content },
            "not one of this project's actions",
        )
        assertTrue(
            data.getValue("logs").jsonObject.getValue("log").jsonPrimitive.content.startsWith("Captures/play/"),
            "$data",
        )
        assertEquals(build.absolutePath, data.getValue("build").jsonPrimitive.content, "outside the project: absolute")
        assertFalse(result.hasErrors)
        assertTrue(result.attachments.isEmpty())
        assertFalse(session.hasChanges, "playing never edits the project")
    }

    @Test
    fun Play_Track_AsksTheGameForTheEndPositions_AndReportsThem() {
        game = Game().apply {
            tracked = """{"t": 10.0042, "tracked": {"Player": [1.5, 0.0, -2.25], "Level/Ball": null}}"""
        }
        val result = ok("seconds" to 10.0, "track" to "Player, Level/Ball,Player")
        val automation = player.automations.last()
        val track = automation.getValue("track").jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("Player", "Level/Ball"), track, "trimmed, duplicates dropped")
        assertTrue(automation.getValue("trackFile").jsonPrimitive.content.endsWith(PlayOps.TRACK_FILE))
        val data = result.data.jsonObject
        assertEquals(10.004, data.getValue("trackedAt").jsonPrimitive.double)
        val tracked = data.getValue("tracked").jsonObject
        assertEquals(listOf(1.5, 0.0, -2.25), tracked.getValue("Player").jsonArray.map { it.jsonPrimitive.double })
        assertEquals(JsonNull, tracked["Level/Ball"], "gone from the scene")
        assertTrue(data.getValue("warnings").jsonArray.isEmpty(), "$data")
        assertFalse(result.hasErrors)
    }

    @Test
    fun Play_Track_AGameThatReportsNothing_GivesNullsAndAWarning() {
        game = Game()
        val data = ok("seconds" to 4.0, "track" to "Player").data.jsonObject
        assertEquals(JsonNull, data["trackedAt"])
        assertEquals(JsonNull, data.getValue("tracked").jsonObject["Player"])
        val warnings = data.getValue("warnings").jsonArray.map { it.jsonPrimitive.content }
        assertTrue(warnings.any { it.contains("no tracked positions") }, "$data")

        game = Game().apply { readsAutomation = false }
        val old = ok("seconds" to 2.0, "track" to "Player").data.jsonObject
        assertTrue(
            old.getValue("warnings").jsonArray.single().jsonPrimitive.content.contains("no entity was tracked"),
            "$old",
        )
    }

    @Test
    fun Play_Track_WithoutTrack_TheGameIsNotAsked() {
        game = Game()
        val data = ok("seconds" to 2.0).data.jsonObject
        assertNull(player.automations.last()["track"])
        assertNull(data["tracked"])
        assertNull(data["trackedAt"])
    }

    @Test
    fun Play_Track_AnEntityTheProjectsSceneDoesNotHave_FailsBeforeTheExport() {
        val result = PlayOps.play.invoke(session, buildJsonObject { put("track", "Nobody/Here") })
        assertTrue(result is OpResult.Failed, "$result")
        assertTrue((result as OpResult.Failed).message.contains("Entity 'Nobody/Here' not found"), result.message)
    }

    @Test
    fun Play_Shots_ComeFromTheGame_WithAContactSheet() {
        game = Game()
        val result = ok("seconds" to 6.0, "shotAt" to "0.5", "shotEvery" to 3.0, "scene" to session.scenes.first().name)
        val env = player.requests.last().environment
        assertEquals("0.5,3,6", env[RunCapture.ENV_SHOTS])
        assertNull(env[RunCapture.ENV_FPS])
        assertEquals(session.scenes.first().name, player.automations.last().getValue("scene").jsonPrimitive.content)
        val data = result.data.jsonObject
        assertEquals(
            listOf(0.5, 3.0, 6.0),
            data.getValue("shots").jsonArray.map { it.jsonObject.getValue("t").jsonPrimitive.double },
        )
        assertTrue(data.getValue("sheet").jsonPrimitive.content.endsWith("/sheet.png"))
        assertEquals(listOf("0.5 s", "3 s", "6 s"), player.sheets.last().map { it.label })
        assertEquals(listOf("sheet.png"), result.attachments.map { it.file.name }, "the sheet, not every shot")

        val one = ok("seconds" to 2.0, "shotAt" to "1")
        assertEquals(JsonNull, one.data.jsonObject["sheet"])
        assertEquals(listOf("shot-1s.png"), one.attachments.map { it.file.name }, "one shot is shown itself")
    }

    @Test
    fun Play_Crash_IsReportedWithItsStack_AndFailsTheCall() {
        game = Game().apply {
            exitCode = 1
            log = """{"level": "ERROR", "source": "crash", "message": "java.lang.IllegalStateException: no camera", "stack": "at Game.start"}
{"level": "ERROR", "source": "game", "message": "Script error"}
{"level": "WARN", "source": "engine", "message": "slow frame"}"""
        }
        val result = ok("seconds" to 3.0)
        val data = result.data.jsonObject
        assertEquals("crash", data.getValue("exit").jsonPrimitive.content)
        assertEquals(
            "java.lang.IllegalStateException: no camera\nat Game.start",
            data.getValue("crash").jsonPrimitive.content,
        )
        assertEquals(
            listOf("game: Script error"),
            data.getValue("errors").jsonArray.map { it.jsonPrimitive.content },
            "the crash is not repeated as an error",
        )
        assertEquals(listOf("engine: slow frame"), data.getValue("warnings").jsonArray.map { it.jsonPrimitive.content })
        assertTrue(result.hasErrors)

        game = Game().apply { exitCode = 1; readsAutomation = false; stderr = "Exception in thread \"main\" java.lang.Error: x\n\tat Main.main\n" }
        val old = ok("seconds" to 3.0).data.jsonObject
        assertEquals("crash", old.getValue("exit").jsonPrimitive.content)
        assertTrue(old.getValue("crash").jsonPrimitive.content.startsWith("Exception in thread \"main\""), "$old")
    }

    @Test
    fun Play_AGameThatDoesNotQuit_IsATimeout() {
        game = Game().apply { exitCode = null }
        val result = ok("seconds" to 2.0)
        assertEquals("timeout", result.data.jsonObject.getValue("exit").jsonPrimitive.content)
        assertEquals(JsonNull, result.data.jsonObject["exitCode"])
        assertTrue(result.hasErrors)
    }

    @Test
    fun Play_ABuildThatIgnoresAutomation_IsStoppedAndSaysWhatWasNotApplied() {
        game = Game().apply { exitCode = null; readsAutomation = false; stderr = "Could not load music\nWARNING: restricted method\n" }
        val result = ok("seconds" to 2.0, "input" to """[{"t": 1, "action": "Hop42", "tap": true}]""")
        val data = result.data.jsonObject
        assertEquals("ok", data.getValue("exit").jsonPrimitive.content, "stopping it was expected")
        assertFalse(data.getValue("automationRead").jsonPrimitive.content.toBoolean())
        val warnings = data.getValue("warnings").jsonArray.map { it.jsonPrimitive.content }
        assertTrue(warnings.any { "does not read automation files" in it && "input timeline was not played" in it }, "$warnings")
        assertTrue("WARNING: restricted method" in warnings)
        assertEquals(
            listOf("Could not load music"),
            data.getValue("errors").jsonArray.map { it.jsonPrimitive.content },
            "stderr stands in for the log",
        )
        assertEquals(JsonNull, data["fps"])
        assertEquals(JsonNull, data.getValue("logs").jsonObject["log"])
        assertTrue(result.hasErrors, "a logged error fails the call")
    }

    @Test
    fun Play_Record_EncodesAConstantRateSequence_OrKeepsTheFrames() {
        game = Game()
        encoder.missing = false
        val result = ok("seconds" to 2.0, "record" to true, "fps" to 20)
        assertEquals("20", player.requests.last().environment[RunCapture.ENV_FPS])
        val data = result.data.jsonObject
        assertTrue(data.getValue("video").jsonPrimitive.content.endsWith("/video.mp4"), "$data")
        assertEquals(2, encoder.calls.last().second, "0 and 50 ms at 20 fps, until the last frame at 90 ms")
        assertFalse(encoder.calls.last().first.exists(), "the sequence is removed")
        assertNull(data["videoFrames"], "frames are dropped once the mp4 exists")
        assertEquals(listOf("0 s", "0.04 s", "0.09 s"), player.sheets.last().map { it.label }, "no shots: the sheet spreads video frames")

        encoder.missing = true
        val frames = ok("seconds" to 2.0, "record" to true, "sheet" to 0).data.jsonObject
        assertEquals(JsonNull, frames["video"])
        assertTrue("mp4 needs ffmpeg" in frames.getValue("videoNote").jsonPrimitive.content)
        assertEquals(3, frames.getValue("videoFrames").jsonObject.getValue("count").jsonPrimitive.int)
        assertEquals(JsonNull, frames["sheet"])

        game = Game().apply { videoFrameMs = emptyList() }
        assertEquals(
            "The game wrote no video frames",
            ok("record" to true, "seconds" to 1.0).data.jsonObject.getValue("videoNote").jsonPrimitive.content,
        )
        encoder.missing = false
    }

    @Test
    fun Play_RejectsBadOptions_BeforeStartingTheGame() {
        val before = player.requests.size
        assertTrue("at most 600" in failure("seconds" to 601.0))
        assertTrue("visible or hidden" in failure("window" to "tiny"))
        assertTrue("together" in failure("width" to 640))
        assertTrue("'fps'" in failure("record" to true, "fps" to 60))
        assertTrue("'t' (seconds), not 'frame'" in failure("input" to """[{"frame": 3, "action": "Jump", "tap": true}]"""))
        assertTrue("not found" in failure("scene" to "Nope"))
        assertTrue("At most" in failure("seconds" to 600.0, "shotEvery" to 1.0))
        assertTrue("Build not found" in PlayOps.play.invoke(session, buildJsonObject { put("build", File(dir, "none").path) }).let { (it as OpResult.Failed).message })
        assertEquals(before, player.requests.size)
    }

    @Test
    fun Play_WithoutAPlayer_SaysWhereItRuns() {
        val editorLike = emptyHeadlessEditorSession({ error("no host") }) { _, _ -> }.also { it.gamePlayer = null }
        try {
            ProjectLifecycleOps.open.invoke(editorLike, buildJsonObject { put("path", session.projectFile.path) })
            val result = PlayOps.play.invoke(editorLike, buildJsonObject { put("build", build.path) })
            assertTrue((result as OpResult.Failed).message.contains("skate CLI or the MCP server"), "$result")
        } finally {
            editorLike.close()
        }
    }
}
