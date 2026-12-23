package com.pafoid.skate.mcp

import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.render.text.WorldTextFacing
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.joml.Vector4f
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorldTextToolsTest {
    private val dir: File = Files.createTempDirectory("skate-mcp-world-text").toFile()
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

    private fun setFields(scene: String, fields: String) =
        ok("component_set", """{"scene":"$scene","entity":"Sign","component":"WorldTextComponent","fields":$fields}""")

    private fun sign(scene: String) = ok("entity_get", """{"scene":"$scene","path":"Sign"}""")

    @Test
    fun WorldText_IsAddedEditedSavedAndReloaded() {
        val folder = JsonPrimitive(dir.path)
        val created = ok("project_create", """{"name":"Label","folder":$folder,"copyEngineDefaults":false}""")
        val project = File(Json.parseToJsonElement(created).jsonObject.getValue("projectFile").jsonPrimitive.content)
        val scene = Json.parseToJsonElement(ok("scene_list")).jsonObject.getValue("default").jsonPrimitive.content

        ok("entity_create", """{"scene":"$scene","name":"Sign","position":"0,2,-5"}""")
        ok("component_add", """{"scene":"$scene","entity":"Sign","type":"WorldTextComponent"}""")
        setFields(scene, """{"text":"Start","size":0.8,"facing":"CAMERA"}""")
        ok("save")
        reopen(project)
        assertTrue("\"text\":\"Start\"" in sign(scene), "the added label was saved")

        setFields(scene, """{"text":"Finish","color":{"x":1,"y":0.8,"z":0,"w":1},"outline":0.6}""")
        ok("undo")
        assertTrue("\"text\":\"Start\"" in sign(scene), "one edit is one undo step")
        ok("redo")
        ok("save")
        reopen(project)
        val reloaded = sign(scene)
        assertTrue("\"text\":\"Finish\"" in reloaded, reloaded)
        assertFalse("\"text\":\"Start\"" in reloaded, reloaded)
        ok("project_close")

        val session = headlessEditorSession(project)
        try {
            val saved = session.entity(session.scene(scene), "Sign")
            val label = checkNotNull(saved.getComponent<WorldTextComponent>()) { "no label" }
            assertEquals("Finish", label.text)
            assertEquals(0.8f, label.size)
            assertEquals(WorldTextFacing.CAMERA, label.facing)
            assertEquals(Vector4f(1f, 0.8f, 0f, 1f), label.color)
            assertEquals(0.6f, label.outline)
        } finally {
            session.close()
        }
    }

    private fun reopen(project: File) {
        ok("project_close")
        ok("project_open", """{"project":${JsonPrimitive(project.path)}}""")
    }
}
