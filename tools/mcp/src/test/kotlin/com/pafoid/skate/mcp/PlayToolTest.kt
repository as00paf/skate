package com.pafoid.skate.mcp

import com.pafoid.skate.editor.capture.CaptureImages
import com.pafoid.skate.editor.operations.GameBuilds
import com.pafoid.skate.editor.operations.GamePlayer
import com.pafoid.skate.editor.operations.PlayAutomation
import com.pafoid.skate.editor.operations.PlayEnd
import com.pafoid.skate.editor.operations.PlayRequest
import com.pafoid.skate.editor.operations.SheetCell
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.render.capture.CapturedFrame
import com.pafoid.skate.engine.render.capture.RunCapture
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** `project_play` (on a fake game player) returns the contact sheet as MCP image content; a crash marks the result. */
class PlayToolTest {
    private var crash = false

    private val player = object : GamePlayer {
        override fun play(request: PlayRequest): PlayEnd {
            val automation = Json.parseToJsonElement(File(request.environment.getValue(PlayAutomation.ENV)).readText()).jsonObject
            val log = if (crash) """{"level": "ERROR", "source": "crash", "message": "boom"}""" else ""
            File(automation["logFile"]!!.jsonPrimitive.content).writeText(log)
            val frame = CapturedFrame(4, 2, ByteArray(4 * 2 * 4) { 0x22 })
            request.environment[RunCapture.ENV_SHOTS]?.split(',')?.forEach { CaptureImages.writePng(frame, File(request.environment[RunCapture.ENV_DIR], "shot-${it}s.png")) }
            request.stdout.writeText("")
            request.stderr.writeText("")
            return PlayEnd(if (crash) 1 else 0, false, 1.0)
        }

        override fun writeSheet(cells: List<SheetCell>, out: File): Boolean {
            CaptureImages.writeSheet(cells.map { CaptureImages.Cell(CapturedFrame(4, 2, ByteArray(32)), it.label) }, out)
            return true
        }
    }

    private val server = SkateMcpServer(
        openSession = { headlessEditorSession(it, { error("no render host") }) { _, _ -> }.also { s -> s.gamePlayer = player } },
        newSession = { emptyHeadlessEditorSession({ error("no render host") }) { _, _ -> }.also { s -> s.gamePlayer = player } },
    )

    private fun call(id: Int, tool: String, args: String): JsonObject =
        Json.parseToJsonElement(server.handle("""{"jsonrpc":"2.0","id":$id,"method":"tools/call","params":{"name":"$tool","arguments":$args}}""")!!)
            .jsonObject["result"]!!.jsonObject

    @Test
    fun ProjectPlay_ReturnsTheSheetAsImageContent_AndACrashIsAnError() {
        val dir = Files.createTempDirectory("skate-mcp-play").toFile()
        try {
            val folder = dir.path.replace("\\", "\\\\")
            assertEquals("false", call(1, "project_create", """{"name":"Played","folder":"$folder","copyEngineDefaults":false}""")["isError"]!!.jsonPrimitive.content)
            val build = File(dir, "Build").apply { mkdirs(); File(this, GameBuilds.GAME_JAR).writeText("") }.path.replace("\\", "\\\\")

            val result = call(2, "project_play", """{"build":"$build","seconds":3,"shotEvery":1}""")
            assertEquals("false", result["isError"]!!.jsonPrimitive.content, "$result")
            val content = result["content"]!!.jsonArray.map { it.jsonObject }
            assertEquals(listOf("text", "image"), content.map { it["type"]!!.jsonPrimitive.content }, "one image: the sheet")
            val data = Json.parseToJsonElement(content[0]["text"]!!.jsonPrimitive.content).jsonObject
            assertEquals("ok", data["exit"]!!.jsonPrimitive.content)
            assertEquals(3, data["shots"]!!.jsonArray.size)
            val sheet = File(dir, "Played").walkTopDown().single { it.name == "sheet.png" }
            assertTrue(Base64.getDecoder().decode(content[1]["data"]!!.jsonPrimitive.content).contentEquals(sheet.readBytes()))

            crash = true
            val crashed = call(3, "project_play", """{"build":"$build","seconds":1}""")
            assertEquals("true", crashed["isError"]!!.jsonPrimitive.content)
            assertTrue(crashed["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content.contains("\"crash\""))
            call(4, "project_close", """{"discard":true}""")
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun ToolDescription_MarksPlayAsAPixelOperation() {
        val tools = Json.parseToJsonElement(server.handle("""{"jsonrpc":"2.0","id":1,"method":"tools/list"}""")!!)
            .jsonObject["result"]!!.jsonObject["tools"]!!.jsonArray.map { it.jsonObject }
        assertTrue(tools.single { it["name"]!!.jsonPrimitive.content == "project_play" }["description"]!!.jsonPrimitive.content.endsWith("[file, needs display]"))
    }
}
