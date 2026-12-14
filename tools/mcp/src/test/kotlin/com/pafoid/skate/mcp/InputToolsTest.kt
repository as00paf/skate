package com.pafoid.skate.mcp

import com.pafoid.skate.cli.SkateCliService
import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.game.samples.FeatureShowcase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The `input_editBindings` and `input_editProjectActions` tools on the MCP session, saved to the project. */
class InputToolsTest {
    private val dir: File = Files.createTempDirectory("skate-mcp-input").toFile()
    private val server = SkateMcpServer()

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun call(id: Int, tool: String, args: String): Pair<Boolean, String> {
        val line = """{"jsonrpc":"2.0","id":$id,"method":"tools/call","params":{"name":"$tool","arguments":$args}}"""
        val res = Json.parseToJsonElement(server.handle(line)!!).jsonObject["result"]!!.jsonObject
        return (res["isError"]!!.jsonPrimitive.content == "true") to res["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
    }

    private fun tool(id: String) = toolName(EditorOperations.find(id)!!)

    private fun <T> reopened(project: File, read: (InputSystem) -> T): T {
        val session = headlessEditorSession(project)
        try {
            return read(session.engine.systemManager.getSystem<InputSystem>()!!)
        } finally {
            session.close()
        }
    }

    @Test
    fun InputTools_EditBindingsAndProjectActions() {
        val project = SkateCliService(out = {}).createSample("feature-showcase", dir)
        val path = project.path.replace("\\", "\\\\")
        call(1, "project_open", """{"project":"$path"}""").let { (e, text) -> assertTrue(!e, text) }

        val rebind = """{"kind":"rebind","action":"${CharacterActions.JUMP}","index":0,"binding":{"type":"key","key":$F9}}"""
        call(2, tool("input.editBindings"), rebind).let { (e, text) -> assertTrue(!e, text) }
        assertTrue(call(3, tool("input.editBindings"), """{"kind":"remove","action":"jump"}""").first, "remove without an index is a tool error")

        val set = FeatureShowcase.inputActions().withAction(ProjectAction(DASH, name = "Dash"))
        call(4, tool("input.editProjectActions"), """{"actions":${set.toJson()}}""").let { (e, text) -> assertTrue(!e, text) }
        call(5, "save", "{}").let { (e, text) -> assertTrue(!e, text) }
        call(6, "project_close", "{}").let { (e, text) -> assertTrue(!e, text) }

        reopened(project) { input ->
            assertEquals(ActionBinding.Key(F9), input.actionMap.bindings(CharacterActions.JUMP).first())
            assertNotNull(input.projectActions.current.action(DASH), "${input.projectActions.current.actions}")
        }
    }

    private companion object {
        const val F9 = 298
        const val DASH = "tools.dash"
    }
}
