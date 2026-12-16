package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The AI kit's worked examples from the command line (CLI-12): a batch builds a solid primitive, a destructible, a
 * catalog prefab and the game's languages headless, and `skate run` plays physics and fails on a throwing script.
 */
class KitGapsCliTest {
    private val dir: File = Files.createTempDirectory("skate-cli-kit-gaps").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private val runner = OperationRunner(out = { out += it }, err = { err += it }, log = {})

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun run(vararg args: String): Int {
        val call = CliArguments.parse(args.toList()).operationCall()!!
        return runner.call(call)
    }

    @Test
    fun Batch_BuildsTheKitsExamplesHeadless_AndRunStepsPhysics() {
        val project = TestProjects.create("Gaps", dir)
        val scene = headlessEditorSession(project).let { s -> try { s.scenes.first().name } finally { s.close() } }
        val batch = File(dir, "gaps.jsonl").apply {
            writeText(
                listOf(
                    """{"op": "entity.createPrimitive", "args": {"scene": "$scene", "type": "CUBE", "name": "Ground", "halfExtents": "10,0.5,10"}}""",
                    """{"op": "entity.createPrimitive", "args": {"scene": "$scene", "type": "SPHERE", "name": "Ball", "halfExtents": "0.5,0.5,0.5", "body": "DYNAMIC"}}""",
                    """{"op": "entity.transform", "args": {"scene": "$scene", "entity": "Ball", "position": "0,6,0"}}""",
                    """{"op": "entity.createPrimitive", "args": {"scene": "$scene", "type": "CUBE", "name": "Crate"}}""",
                    """{"op": "component.add", "args": {"scene": "$scene", "entity": "Crate", "type": "DestructibleComponent"}}""",
                    """{"op": "prefab.spawn", "args": {"scene": "$scene", "prefab": "RAIL"}}""",
                    """{"op": "project.setLanguages", "args": {"languages": "en,fr", "startup": "fr"}}""",
                ).joinToString("\n"),
            )
        }
        assertEquals(0, runner.batch(project.path, batch, dryRun = false), err.joinToString())

        val session = headlessEditorSession(project)
        try {
            val saved = session.scene(scene)
            assertEquals(BodyType.Static, session.entity(saved, "Ground").getComponent<RigidBody3D>()!!.bodyType)
            assertNotNull(session.entity(saved, "Ground").getComponent<BoxCollider3D>())
            assertNotNull(session.entity(saved, "Crate").getComponent<DestructibleComponent>(), "saved with the scene")
            assertTrue(saved.children.any { it.name.contains("Rail", ignoreCase = true) }, saved.children.joinToString { it.name })
            assertEquals(listOf("en", "fr"), session.project.supportedLanguages)
            assertEquals("fr", session.project.startupLanguage)
        } finally {
            session.close()
        }

        out.clear()
        assertEquals(0, run("run", project.path, "--frames", "180", "--track", "Ball"), err.joinToString())
        val result = Json.parseToJsonElement(out.single()).jsonObject
        val ballY = result["tracked"]!!.jsonObject["Ball"]!!.jsonArray[1].jsonPrimitive.float
        assertTrue(ballY in 1.6f..2.2f, "the ball fell onto the ground: y = $ballY")
    }

    @Test
    fun Run_Fails_WhenAScriptThrows() {
        val project = TestProjects.create("Throws", dir)
        File(project.parentFile, "Assets/Scripts/Boom.lua").apply { parentFile.mkdirs() }.writeText("function onUpdate(ctx, dt)\n  error('kaboom')\nend")
        val scene = headlessEditorSession(project).let { s -> try { s.scenes.first().name } finally { s.close() } }
        val batch = File(dir, "boom.jsonl").apply {
            writeText(
                listOf(
                    """{"op": "entity.create", "args": {"scene": "$scene", "name": "Bomb"}}""",
                    """{"op": "component.add", "args": {"scene": "$scene", "entity": "Bomb", "type": "ScriptComponent"}}""",
                    """{"op": "component.set", "args": {"scene": "$scene", "entity": "Bomb", "component": "ScriptComponent", "fields": {"path": "Assets/Scripts/Boom.lua"}}}""",
                ).joinToString("\n"),
            )
        }
        assertEquals(0, runner.batch(project.path, batch, dryRun = false), err.joinToString())
        err.clear()
        assertNotEquals(0, run("run", project.path, "--frames", "3"))
        assertTrue(err.any { "Assets/Scripts/Boom.lua:2" in it && "kaboom" in it }, err.joinToString())
    }
}
