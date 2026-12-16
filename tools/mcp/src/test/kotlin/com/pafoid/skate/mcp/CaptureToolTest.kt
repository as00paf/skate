package com.pafoid.skate.mcp

import com.pafoid.skate.editor.capture.CaptureImages
import com.pafoid.skate.editor.operations.CaptureOutcome
import com.pafoid.skate.editor.operations.CaptureRequest
import com.pafoid.skate.editor.operations.RenderHost
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.render.capture.CapturedFrame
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

/** `scene_capture` returns its PNG as MCP image content (on a fake render host); logged errors mark the result. */
class CaptureToolTest {
    private var errors = emptyList<String>()
    private var frameSize = 8 to 4

    private val host = object : RenderHost {
        override fun capture(request: CaptureRequest): CaptureOutcome {
            val (w, h) = frameSize
            val random = java.util.Random(3)
            val frame = CapturedFrame(w, h, ByteArray(w * h * 4).also(random::nextBytes))
            val shots = request.shots.map { CaptureOutcome.Shot(it, File(request.outDir, "frame-$it.png").also { f -> CaptureImages.writePng(frame, f) }) }
            return CaptureOutcome(shots, null, ScenePlayer.Run(request.lastFrame, 1.0, emptyList()), errors, emptyList())
        }

        override fun close() = Unit
    }

    private val server = SkateMcpServer(
        openSession = { headlessEditorSession(it, { host }) { _, _ -> } },
        newSession = { emptyHeadlessEditorSession({ host }) { _, _ -> } },
    )

    private fun call(id: Int, tool: String, args: String): JsonObject =
        Json.parseToJsonElement(server.handle("""{"jsonrpc":"2.0","id":$id,"method":"tools/call","params":{"name":"$tool","arguments":$args}}""")!!)
            .jsonObject["result"]!!.jsonObject

    @Test
    fun SceneCapture_ReturnsThePngAsImageContent_NextToTheJson() {
        val dir = Files.createTempDirectory("skate-mcp-capture").toFile()
        try {
            val folder = dir.path.replace("\\", "\\\\")
            assertEquals("false", call(1, "project_create", """{"name":"Shots","folder":"$folder","copyEngineDefaults":false}""")["isError"]!!.jsonPrimitive.content)

            val result = call(2, "scene_capture", """{"frames":1}""")
            assertEquals("false", result["isError"]!!.jsonPrimitive.content, "$result")
            val content = result["content"]!!.jsonArray.map { it.jsonObject }
            assertEquals(listOf("text", "image"), content.map { it["type"]!!.jsonPrimitive.content })
            assertTrue(content[0]["text"]!!.jsonPrimitive.content.contains("\"shots\""))
            assertEquals("image/png", content[1]["mimeType"]!!.jsonPrimitive.content)
            val png = Base64.getDecoder().decode(content[1]["data"]!!.jsonPrimitive.content)
            val shot = File(dir, "Shots").walkTopDown().single { it.name == "frame-1.png" }
            assertTrue(png.contentEquals(shot.readBytes()), "a small PNG is sent as it is")

            errors = listOf("boom")
            val failed = call(3, "scene_capture", "{}")
            assertEquals("true", failed["isError"]!!.jsonPrimitive.content)
            assertEquals(2, failed["content"]!!.jsonArray.size, "the image is still there")

            errors = emptyList()
            frameSize = 1200 to 1000
            val big = call(4, "scene_capture", "{}")
            val data = big["content"]!!.jsonArray[1].jsonObject["data"]!!.jsonPrimitive.content
            assertTrue(Base64.getDecoder().decode(data).size <= MAX_IMAGE_BYTES, "a large PNG is sent as a preview")
            call(5, "project_close", """{"discard":true}""")
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun ToolDescriptions_MarkPixelOperations() {
        val tools = Json.parseToJsonElement(server.handle("""{"jsonrpc":"2.0","id":1,"method":"tools/list"}""")!!)
            .jsonObject["result"]!!.jsonObject["tools"]!!.jsonArray.map { it.jsonObject }
        val capture = tools.single { it["name"]!!.jsonPrimitive.content == "scene_capture" }
        assertTrue(capture["description"]!!.jsonPrimitive.content.endsWith("[file, needs display]"))
    }
}
