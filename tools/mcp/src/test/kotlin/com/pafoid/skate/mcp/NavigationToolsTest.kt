package com.pafoid.skate.mcp

import com.pafoid.skate.cli.SkateCliService
import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.navigation.NavFormat
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.joml.Vector3f
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The `navigation_bake` tool on the MCP session: baked headless, undoable, saved with `save`. */
class NavigationToolsTest {
    private val dir: File = Files.createTempDirectory("skate-mcp-navigation").toFile()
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

    private fun <T> session(project: File, block: (EditorSession) -> T): T {
        val session = headlessEditorSession(project)
        try {
            return block(session)
        } finally {
            session.close()
        }
    }

    @Test
    fun NavigationBakeTool_BakesUndoesAndSaves() {
        val project = SkateCliService(out = {}).createSample("feature-showcase", dir)
        val sceneName = session(project) { s ->
            val scene = s.scenes.first()
            scene.addChild(
                GameObject("Nav Floor").addComponent(Transform(Vector3f(1000f, -0.5f, 0f)))
                    .addComponent(RigidBody3D(0f, BodyType.Static))
                    .addComponent(BoxCollider3D(Vector3f(5f, 0.5f, 5f))),
            )
            scene.addChild(
                GameObject("Navigation").addComponent(Transform(Vector3f(1000f, 0f, 0f)))
                    .addComponent(NavigationComponent(size = Vector3f(8f, 4f, 8f), cellSize = 0.5f)),
            )
            scene.isDirty = true
            s.save()
            scene.name
        }
        val tool = toolName(EditorOperations.find("navigation.bake")!!)
        assertEquals("navigation_bake", tool)
        val path = project.path.replace("\\", "\\\\")
        call(1, "project_open", """{"project":"$path"}""").let { (e, text) -> assertTrue(!e, text) }
        call(2, tool, """{"scene":"$sceneName","entity":"Navigation"}""").let { (e, text) -> assertTrue(!e, text) }
        call(3, "undo", "{}").let { (e, text) -> assertTrue(!e, text) }
        call(4, "redo", "{}").let { (e, text) -> assertTrue(!e, text) }
        call(5, "save", "{}").let { (e, text) -> assertTrue(!e, text) }
        call(6, "project_close", "{}").let { (e, text) -> assertTrue(!e, text) }

        val file = File(ProjectLayout.scenesDir(project.parentFile), "$sceneName.${NavFormat.EXTENSION}")
        val guid = AssetMeta.read(file)!!.guid.value
        session(project) { s ->
            assertEquals(guid, s.entity(s.scene(sceneName), "Navigation").getComponent<NavigationComponent>()!!.navData)
        }
    }
}
