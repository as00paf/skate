package com.pafoid.skate.mcp

import com.pafoid.skate.editor.operations.CaptureOutcome
import com.pafoid.skate.editor.operations.CaptureRequest
import com.pafoid.skate.editor.operations.RenderHost
import com.pafoid.skate.editor.operations.ReplayProgress
import com.pafoid.skate.editor.operations.ReplayVideoOutcome
import com.pafoid.skate.editor.operations.ReplayVideoRequest
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReplayToolTest {
    private val host = object : RenderHost {
        override fun capture(request: CaptureRequest): CaptureOutcome = error("not a capture")

        override fun exportReplay(request: ReplayVideoRequest, progress: ReplayProgress): ReplayVideoOutcome {
            request.video.file.writeBytes(byteArrayOf(1))
            val run = ScenePlayer.Run(request.frames, 1.0, emptyList())
            return ReplayVideoOutcome(run, request.video.file, request.range, 30, emptyList(), listOf("quiet"))
        }

        override fun close() = Unit
    }

    private val server = SkateMcpServer(newSession = { emptyHeadlessEditorSession({ host }) { _, _ -> } })

    private fun request(id: Int, method: String, params: String): JsonObject {
        val line = """{"jsonrpc":"2.0","id":$id,"method":"$method","params":$params}"""
        return Json.parseToJsonElement(requireNotNull(server.handle(line))).jsonObject.getValue("result").jsonObject
    }

    private fun call(id: Int, tool: String, args: String): Pair<Boolean, String> {
        val result = request(id, "tools/call", """{"name":"$tool","arguments":$args}""")
        val text = result.getValue("content").jsonArray.first().jsonObject.getValue("text").jsonPrimitive.content
        return (result.getValue("isError").jsonPrimitive.content == "true") to text
    }

    @Test
    fun ReplayExport_IsATool_ThatRequiresTheFile_AndReturnsTheVideosPath() {
        val tools = request(1, "tools/list", "{}").getValue("tools").jsonArray.map { it.jsonObject }
        val tool = tools.single { it.getValue("name").jsonPrimitive.content == "replay_export" }
        assertTrue(tool.getValue("description").jsonPrimitive.content.endsWith("[file, needs display]"))
        assertEquals("[\"out\"]", tool.getValue("inputSchema").jsonObject.getValue("required").toString())

        val dir = Files.createTempDirectory("skate-mcp-replay").toFile()
        try {
            val folder = dir.path.replace("\\", "\\\\")
            val created = call(2, "project_create", """{"name":"Take","folder":"$folder","copyEngineDefaults":false}""")
            assertTrue(!created.first, created.second)
            val (failed, text) = call(3, "replay_export", """{"seconds":1,"out":"take.avi"}""")
            assertTrue(!failed, text)
            assertEquals("take.avi", Json.parseToJsonElement(text).jsonObject.getValue("video").jsonPrimitive.content)
            val refused = call(4, "replay_export", """{"seconds":1,"out":"take.mp4"}""")
            assertTrue(refused.first && ".avi" in refused.second, refused.second)
            call(5, "project_close", """{"discard":true}""")
        } finally {
            dir.deleteRecursively()
        }
    }
}
