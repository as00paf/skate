package com.pafoid.skate.mcp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class EntityTagToolsTest {
    private val dir: File = Files.createTempDirectory("skate-mcp-entity-tag").toFile()
    private val server = SkateMcpServer()
    private var id = 0

    @AfterTest
    fun cleanup() {
        runCatching { ok("project_close", """{"discard":true}""") }
        runCatching { dir.deleteRecursively() }
    }

    private fun ok(tool: String, args: String = "{}"): String {
        val params = """{"name":"$tool","arguments":$args}"""
        val line = """{"jsonrpc":"2.0","id":${++id},"method":"tools/call","params":$params}"""
        val response = Json.parseToJsonElement(checkNotNull(server.handle(line)) { "no response to $tool" }).jsonObject
        val result = response.getValue("result").jsonObject
        val text = result.getValue("content").jsonArray.first().jsonObject.getValue("text").jsonPrimitive.content
        assertEquals("false", result.getValue("isError").jsonPrimitive.content, "$tool $args: $text")
        return text
    }

    private fun tag(scene: String): String {
        val entity = Json.parseToJsonElement(ok("entity_get", """{"scene":"$scene","path":"Ammo"}""")).jsonObject
        return entity["tag"]?.jsonPrimitive?.content.orEmpty()
    }

    @Test
    fun EntityTag_IsSetUndoneSavedAndReloaded() {
        val folder = JsonPrimitive(dir.path)
        val created = ok("project_create", """{"name":"Tag","folder":$folder,"copyEngineDefaults":false}""")
        val project = File(Json.parseToJsonElement(created).jsonObject.getValue("projectFile").jsonPrimitive.content)
        val scene = Json.parseToJsonElement(ok("scene_list")).jsonObject.getValue("default").jsonPrimitive.content

        ok("entity_create", """{"scene":"$scene","name":"Ammo"}""")
        ok("entity_setTag", """{"scene":"$scene","entity":"Ammo","tag":"AmmoWidget"}""")
        assertEquals("AmmoWidget", tag(scene))
        ok("undo")
        assertEquals("", tag(scene))
        ok("redo")
        ok("save")
        ok("project_close")
        ok("project_open", """{"project":${JsonPrimitive(project.path)}}""")
        assertEquals("AmmoWidget", tag(scene))
    }
}
