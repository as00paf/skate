package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.GameBuilds
import com.pafoid.skate.editor.operations.GamePlayer
import com.pafoid.skate.editor.operations.PlayAutomation
import com.pafoid.skate.editor.operations.PlayEnd
import com.pafoid.skate.editor.operations.PlayRequest
import com.pafoid.skate.editor.operations.SheetCell
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.render.capture.RunCapture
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

/** `skate op project.play` on a fake game player: the shots, the input file, and a crash that exits non-zero. */
class ProjectPlayCliTest {
    private val dir: File = Files.createTempDirectory("skate-cli-play").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private var crash = false
    private val requests = ArrayList<PlayRequest>()

    /** Acts as a game that reads the automation file: writes its log and the shots it was asked for. */
    private val player = object : GamePlayer {
        override fun play(request: PlayRequest): PlayEnd {
            requests += request
            val automation = Json.parseToJsonElement(File(request.environment.getValue(PlayAutomation.ENV)).readText()).jsonObject
            val log = if (crash) """{"level": "ERROR", "source": "crash", "message": "boom", "stack": "at Game"}""" else """{"level": "INFO", "source": "game", "message": "hi"}"""
            File(automation["logFile"]!!.jsonPrimitive.content).writeText(log)
            request.environment[RunCapture.ENV_SHOTS]?.split(',')?.forEach { File(request.environment[RunCapture.ENV_DIR], "shot-${it}s.png").writeBytes(byteArrayOf(1)) }
            request.stdout.writeText("")
            request.stderr.writeText("")
            return PlayEnd(if (crash) 1 else 0, false, 1.0)
        }

        override fun writeSheet(cells: List<SheetCell>, out: File): Boolean = true.also { out.writeBytes(byteArrayOf(1)) }
    }

    private val runner = OperationRunner(
        out = { out += it },
        err = { err += it },
        log = {},
        openSession = { headlessEditorSession(it, { error("no render host") }) { _, _ -> }.also { s -> s.gamePlayer = player } },
    )

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    @Test
    fun Play_WritesTheShots_PassesTheInputFile_AndExitsNonZeroOnACrash() {
        val project = TestProjects.create("Played", dir)
        val build = File(dir, "Build").apply { mkdirs(); File(this, GameBuilds.GAME_JAR).writeText("") }
        File(project.parentFile, "moves.jsonl").writeText("""{"t": 0.5, "action": "Jump", "tap": true}""")
        val args = CliArguments.parse(
            listOf("op", "project.play", project.path, "--build", build.path, "--seconds", "4", "--shotAt", "1,2", "--input", "moves.jsonl", "--window", "hidden"),
        ) as CliCommand.Op
        assertEquals(0, runner.run(args.id, args.project, args.args, args.dryRun), err.joinToString())
        val result = Json.parseToJsonElement(out.first()).jsonObject
        assertEquals("ok", result["exit"]!!.jsonPrimitive.content)
        assertEquals(2, result["shots"]!!.jsonArray.size)
        assertTrue(result["sheet"]!!.jsonPrimitive.content.startsWith("Captures/play/"), "$result")
        assertEquals("1,2", requests.single().environment[RunCapture.ENV_SHOTS])
        val automation = Json.parseToJsonElement(File(requests.single().environment.getValue(PlayAutomation.ENV)).readText()).jsonObject
        assertEquals("Jump", automation["input"]!!.jsonArray.single().jsonObject["action"]!!.jsonPrimitive.content, "the input file is read relative to the project")

        crash = true
        out.clear()
        assertEquals(1, runner.run(args.id, args.project, args.args, args.dryRun))
        val crashed = Json.parseToJsonElement(out.single()).jsonObject
        assertEquals("crash", crashed["exit"]!!.jsonPrimitive.content)
        assertEquals("boom\nat Game", crashed["crash"]!!.jsonPrimitive.content)
    }

    @Test
    fun Ops_MarksPlayAsAPixelOperation() {
        assertEquals(0, runner.list("project"))
        assertTrue(out.any { it.startsWith("project.play  [file, needs display]") }, out.joinToString("\n"))
    }
}
