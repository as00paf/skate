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
import kotlin.test.assertTrue

class ClothToolsTest {
    private val dir: File = Files.createTempDirectory("skate-mcp-cloth").toFile()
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

    @Test
    fun ClothTools_ApplyAPresetUndoAndInspect() {
        ok("project_create", """{"name":"Cloth","folder":${JsonPrimitive(dir.path)},"copyEngineDefaults":false}""")
        val scene = Json.parseToJsonElement(ok("scene_list")).jsonObject.getValue("default").jsonPrimitive.content
        val banner = """"scene":"$scene","entity":"Banner""""
        ok("entity_create", """{"scene":"$scene","name":"Banner"}""")
        ok("component_add", """{$banner,"type":"ClothComponent"}""")

        ok("cloth_applyPreset", """{$banner,"preset":"CAPE"}""")
        assertTrue("\"particles\":35" in ok("cloth_inspect", "{$banner}"))
        ok("undo")
        assertTrue("\"particles\":40" in ok("cloth_inspect", "{$banner}"))
        assertTrue("\"rebuilt\":false" in ok("cloth_rebuild", "{$banner}"))
    }
}
