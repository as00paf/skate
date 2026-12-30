package com.pafoid.skate.mcp

import com.pafoid.skate.editor.capture.CaptureImages
import com.pafoid.skate.editor.operations.CaptureOutcome
import com.pafoid.skate.editor.operations.CaptureRequest
import com.pafoid.skate.editor.operations.FfmpegEncoder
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

class CaptureToolTest {
    private var errors = emptyList<String>()
    private var frameSize = 8 to 4

    private val host = object : RenderHost {
        override fun capture(request: CaptureRequest): CaptureOutcome {
            val (w, h) = frameSize
            val random = java.util.Random(3)
            val frame = CapturedFrame(w, h, ByteArray(w * h * 4).also(random::nextBytes))
            val shots = request.shots.mapIndexed { i, f -> CaptureOutcome.Shot(f, request.shotFile(i, f).also { CaptureImages.writePng(frame, it) }) }
            val sheet = if (request.sheet) {
                File(request.outDir, "sheet.png").also { CaptureImages.writeSheet(shots.filter { s -> request.onSheet(s.frame) }.map { CaptureImages.Cell(frame, "f") }, it) }
            } else {
                null
            }
            return CaptureOutcome(shots, sheet, ScenePlayer.Run(request.lastFrame, 1.0, emptyList()), errors, emptyList())
        }

        override fun close() = Unit
    }

    private val noFfmpeg = FfmpegEncoder(locate = { null })

    private val server = SkateMcpServer(
        openSession = { headlessEditorSession(it, { host }) { _, _ -> }.also { s -> s.videoEncoder = noFfmpeg } },
        newSession = { emptyHeadlessEditorSession({ host }) { _, _ -> }.also { s -> s.videoEncoder = noFfmpeg } },
    )

    private fun call(id: Int, tool: String, args: String): JsonObject {
        val params = """{"name":"$tool","arguments":$args}"""
        val response = server.handle("""{"jsonrpc":"2.0","id":$id,"method":"tools/call","params":$params}""")
        return Json.parseToJsonElement(checkNotNull(response) { "No response to $tool" })
            .jsonObject.getValue("result").jsonObject
    }

    private fun JsonObject.text(key: String): String = getValue(key).jsonPrimitive.content

    @Test
    fun SceneCapture_ReturnsThePngAsImageContent_NextToTheJson() {
        val dir = Files.createTempDirectory("skate-mcp-capture").toFile()
        try {
            val folder = dir.path.replace("\\", "\\\\")
            val project = """{"name":"Shots","folder":"$folder","copyEngineDefaults":false}"""
            val created = call(1, "project_create", project)
            assertEquals("false", created.text("isError"))

            val events = """[{"frame":0,"action":"ui.confirm","tap":true}]"""
            val result = call(2, "scene_capture", """{"frames":1,"input":$events}""")
            assertEquals("false", result.text("isError"), "$result")
            val content = result.getValue("content").jsonArray.map { it.jsonObject }
            assertEquals(listOf("text", "image"), content.map { it.text("type") })
            assertTrue(content[0].text("text").contains("\"shots\""))
            assertEquals("image/png", content[1].text("mimeType"))
            val png = Base64.getDecoder().decode(content[1].text("data"))
            val shot = File(dir, "Shots").walkTopDown().single { it.name == "frame-0001.png" }
            assertTrue(png.contentEquals(shot.readBytes()), "a small PNG is sent as it is")

            errors = listOf("boom")
            val failed = call(3, "scene_capture", "{}")
            assertEquals("true", failed.text("isError"))
            assertEquals(2, failed.getValue("content").jsonArray.size, "the image is still there")

            errors = emptyList()
            frameSize = 1200 to 1000
            val big = call(4, "scene_capture", "{}")
            val data = big.getValue("content").jsonArray[1].jsonObject.text("data")
            assertTrue(Base64.getDecoder().decode(data).size <= MAX_IMAGE_BYTES, "a large PNG is sent as a preview")
            call(5, "project_close", """{"discard":true}""")
        } finally {
            dir.deleteRecursively()
        }
    }
}
