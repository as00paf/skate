package com.pafoid.skate.mcp

import com.pafoid.skate.cli.SkateCliService
import com.pafoid.skate.editor.operations.EditorOperations
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SkateMcpServerTest {
    private val server = SkateMcpServer()

    private fun rpc(line: String): JsonObject = Json.parseToJsonElement(server.handle(line)!!).jsonObject

    private fun call(id: Int, tool: String, args: String): Pair<Boolean, String> {
        val r = rpc("""{"jsonrpc":"2.0","id":$id,"method":"tools/call","params":{"name":"$tool","arguments":$args}}""")
        val res = r["result"]!!.jsonObject
        return (res["isError"]!!.jsonPrimitive.content == "true") to
            res["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
    }

    private fun toolNames(): List<String> = rpc("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""")["result"]!!
        .jsonObject["tools"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }

    @Test
    fun Mcp_ToolsAreTheOperationsPlusTheSessionTools() {
        val init = rpc("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}""")
        assertEquals(PROTOCOL_VERSION, init["result"]!!.jsonObject["protocolVersion"]!!.jsonPrimitive.content)
        val expected = EditorOperations.all.map(::toolName) + SESSION_TOOLS + LEGACY_TOOLS.keys
        assertEquals(expected.sorted(), toolNames().sorted())
        assertTrue(LEGACY_TOOLS.values.all { Regex("^[A-Z]{2,4}-\\d+$").matches(it) }, "each legacy tool names the task that replaces it")
    }

    @Test
    fun Mcp_OperationSchemasComeFromTheirParams() {
        val tools = rpc("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""")["result"]!!.jsonObject["tools"]!!.jsonArray.map { it.jsonObject }
        EditorOperations.all.forEach { op ->
            val schema = tools.single { it["name"]!!.jsonPrimitive.content == toolName(op) }["inputSchema"]!!.jsonObject
            val properties = schema["properties"]!!.jsonObject
            op.params.forEach { p -> assertEquals(p.type.jsonType, properties[p.name]!!.jsonObject["type"]!!.jsonPrimitive.content, "${op.id}.${p.name}") }
            assertTrue("project" in properties)
            assertEquals(op.params.filter { it.required }.map { it.name }, schema["required"]!!.jsonArray.map { it.jsonPrimitive.content })
        }
    }

    @Test
    fun Mcp_NotificationsGetNoResponseAndBadInputIsRejected() {
        assertNull(server.handle("""{"jsonrpc":"2.0","method":"notifications/initialized"}"""))
        assertEquals(-32700, rpc("not json")["error"]!!.jsonObject["code"]!!.jsonPrimitive.content.toInt())
        assertEquals(-32601, rpc("""{"jsonrpc":"2.0","id":3,"method":"nope"}""")["error"]!!.jsonObject["code"]!!.jsonPrimitive.content.toInt())
        assertTrue(call(4, "scene_list", "{}").first, "no project open")
        assertEquals(-32602, rpc("""{"jsonrpc":"2.0","id":5,"method":"tools/call","params":{"name":"x"}}""")["error"]!!.jsonObject["code"]!!.jsonPrimitive.content.toInt())
    }

    @Test
    fun Mcp_SessionRunsQueriesAndKeepsTheProjectOpen() {
        val dir = Files.createTempDirectory("skate-mcp").toFile()
        try {
            val project = SkateCliService(out = {}).createSample("feature-showcase", dir).path.replace("\\", "\\\\")
            val (e1, scenes) = call(10, "scene_list", """{"project":"$project"}""")
            assertTrue(!e1 && scenes.contains("FeatureShowcase"), scenes)

            val (e2, entities) = call(11, "scene_entities", """{"scene":"FeatureShowcase"}""")
            assertTrue(!e2 && entities.contains("Box_0") && entities.contains("RigidBody3D"), entities)

            val (e3, entity) = call(12, "entity_get", """{"scene":"FeatureShowcase","path":"[Physics] Box_0"}""")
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
            val (e6, export) = call(20, "export_project", """{"project":"$project","out":"$out"}""")
            assertTrue(!e6, export)
            assertTrue(dir.resolve("out").resolve("game.bin").exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
