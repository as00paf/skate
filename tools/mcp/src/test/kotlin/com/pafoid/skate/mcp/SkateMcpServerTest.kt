package com.pafoid.skate.mcp

import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.headlessEditorSession
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SkateMcpServerTest {
    private val server = SkateMcpServer()

    private fun rpc(line: String): JsonObject =
        Json.parseToJsonElement(checkNotNull(server.handle(line)) { "No response to $line" }).jsonObject

    private fun JsonObject.obj(key: String): JsonObject = getValue(key).jsonObject

    private fun JsonObject.text(key: String): String = getValue(key).jsonPrimitive.content

    private fun listedTools(): List<JsonObject> =
        rpc("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""").obj("result").getValue("tools").jsonArray
            .map { it.jsonObject }

    private fun errorCode(line: String): Int = rpc(line).obj("error").text("code").toInt()

    private fun call(id: Int, tool: String, args: String): Pair<Boolean, String> {
        val r = rpc("""{"jsonrpc":"2.0","id":$id,"method":"tools/call","params":{"name":"$tool","arguments":$args}}""")
        val res = r.obj("result")
        return (res.text("isError") == "true") to
            res.getValue("content").jsonArray[0].jsonObject.text("text")
    }

    private fun toolNames(): List<String> = listedTools().map { it.text("name") }

    @Test
    fun Mcp_ToolsAreTheOperationsPlusTheSessionTools() {
        val init = rpc("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}""")
        assertEquals(PROTOCOL_VERSION, init.obj("result").text("protocolVersion"))
        assertEquals((EditorOperations.all.map(::toolName) + SESSION_TOOLS).sorted(), toolNames().sorted())
    }

    @Test
    fun Mcp_OperationSchemasComeFromTheirParams() {
        val tools = listedTools()
        EditorOperations.all.forEach { op ->
            val schema = tools.single { it.text("name") == toolName(op) }.obj("inputSchema")
            val properties = schema.obj("properties")
            op.params.forEach { p ->
                val type = properties.obj(p.name).getValue("type")
                val types = (type as? JsonArray ?: listOf(type)).map { it.jsonPrimitive.content }
                assertEquals(p.jsonTypes, types, "${op.id}.${p.name}")
            }
            assertTrue("project" in properties)
            val required = schema.getValue("required").jsonArray.map { it.jsonPrimitive.content }
            assertEquals(op.params.filter { it.required }.map { it.name }, required)
        }
    }

    @Test
    fun Mcp_RequestsAndRepliesAreUtf8() {
        val request = """{"jsonrpc":"2.0","id":6,"method":"Café"}"""
        val replies = ByteArrayOutputStream()
        server.serve(request.toByteArray(Charsets.UTF_8).inputStream(), replies)
        val message = Json.parseToJsonElement(replies.toString(Charsets.UTF_8)).jsonObject.obj("error").text("message")
        assertEquals("Method not found: Café", message)
    }

    @Test
    fun Mcp_EndOfInputAfterARun_LeavesNoSavesFolder() {
        val dir = Files.createTempDirectory("skate-mcp").toFile()
        try {
            val project = createSample("falling-blocks", dir).invariantSeparatorsPath
            var saves: File? = null
            val server = SkateMcpServer(openSession = { file ->
                headlessEditorSession(file) { _, _ -> }.also { saves = it.playEngine().savesDir }
            })
            val params = """{"name":"scene_run","arguments":{"project":"$project","frames":1}}"""
            val request = """{"jsonrpc":"2.0","id":7,"method":"tools/call","params":$params}"""
            val replies = ByteArrayOutputStream()
            server.serve(request.byteInputStream(), replies)
            val reply = replies.toString(Charsets.UTF_8)
            assertTrue("\"isError\":false" in reply, reply)
            assertEquals(false, saves?.exists(), "$saves")
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun Mcp_NotificationsGetNoResponseAndBadInputIsRejected() {
        assertNull(server.handle("""{"jsonrpc":"2.0","method":"notifications/initialized"}"""))
        assertEquals(-32700, errorCode("not json"))
        assertEquals(-32601, errorCode("""{"jsonrpc":"2.0","id":3,"method":"nope"}"""))
        assertTrue(call(4, "scene_list", "{}").first, "no project open")
        assertEquals(-32602, errorCode("""{"jsonrpc":"2.0","id":5,"method":"tools/call","params":{"name":"x"}}"""))
    }

    @Test
    fun Mcp_SessionRunsQueriesAndKeepsTheProjectOpen() {
        val dir = Files.createTempDirectory("skate-mcp").toFile()
        try {
            val project = createSample("feature-showcase", dir).path.replace("\\", "\\\\")
            val (e1, scenes) = call(10, "scene_list", """{"project":"$project"}""")
            assertTrue(!e1 && scenes.contains("FeatureShowcase"), scenes)

            val (e2, entities) = call(11, "scene_entities", """{"scene":"FeatureShowcase"}""")
            assertTrue(!e2 && entities.contains("Box_0") && entities.contains("RigidBody3D"), entities)

            val boxArgs = """{"scene":"FeatureShowcase","path":"[Physics] Area/[Physics] Box_0"}"""
            val (e3, entity) = call(12, "entity_get", boxArgs)
            assertTrue(!e3 && entity.contains("Box_0"), entity)
            assertTrue(call(13, "entity_get", """{"scene":"FeatureShowcase","path":"Nope"}""").first)
            assertTrue(call(14, "logs_list", """{"limit":"x"}""").first, "a bad argument is a tool error")

            val (e4, undo) = call(15, "undo", "{}")
            assertTrue(!e4 && undo.contains("\"undone\":false"), undo)
            call(16, "save", "{}").let { (e, text) -> assertTrue(!e, text) }
            call(17, "project_close", "{}").let { (e, text) -> assertTrue(!e, text) }
            assertTrue(call(18, "scene_list", "{}").first, "closed")
            val (e5, info) = call(19, "project_open", """{"project":"$project"}""")
            assertTrue(!e5 && info.contains("FeatureShowcase"), info)

            val out = dir.resolve("out").path.replace("\\", "\\\\")
            val (e6, export) = call(20, "project_export", """{"project":"$project","outputDir":"$out","target":"PACK_ONLY"}""")
            assertTrue(!e6, export)
            assertTrue(dir.resolve("out").resolve("game.bin").exists())

            val (e7, run) = call(21, "scene_run", """{"frames":2}""")
            assertTrue(!e7 && run.contains("\"scene\":\"FeatureShowcase\"") && run.contains("\"frames\":2"), run)
            val (e8, afterRun) = call(22, "undo", "{}")
            assertTrue(!e8 && afterRun.contains("\"undone\":false"), "a run leaves nothing to undo: $afterRun")
            call(23, "project_close", """{"discard":true}""").let { (e, text) -> assertTrue(!e, text) }
            assertTrue(dir.deleteRecursively(), "still open: ${dir.walk().filter { it.isFile }.toList()}")
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun Mcp_ProjectCreateWorksWithNoProjectOpen() {
        val dir = Files.createTempDirectory("skate-mcp").toFile()
        try {
            val folder = dir.path.replace("\\", "\\\\")
            assertTrue(call(1, "project_close", "{}").first, "nothing to close yet")
            val (e1, created) = call(2, "project_create", """{"name":"Fresh","folder":"$folder","copyEngineDefaults":false}""")
            assertTrue(!e1 && created.contains("Fresh.skateproject"), created)
            val (e2, scenes) = call(3, "scene_list", "{}")
            assertTrue(!e2 && scenes.contains("MainScene"), "the created project is the open one: $scenes")
            assertTrue(call(4, "project_create", """{"name":"Fresh","folder":"$folder"}""").first, "an existing folder is refused")
            call(5, "project_close", """{"discard":true}""").let { (e, text) -> assertTrue(!e, text) }
        } finally {
            dir.deleteRecursively()
        }
    }
}
