package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import io.mockk.every
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** editor.select and editor.inspector.set on a scene the session holds, with the editor's real undo history. */
class EditorAutomationOpsTest {
    private val logger = LoggerService()
    private val undo = UndoRedoManager(EventSystem(), logger)
    private val scene = Scene("Main")
    private val other = Scene("Other")
    private val cube = GameObject("Cube").addComponent(Transform()).also { scene.addChild(it) }
    private val lamp = light("Lamp").also { scene.addChild(it) }
    private val bulb = light("Bulb").also { lamp.addChild(it) }
    private val session = mockEditorSession(undo, logger).also {
        every { it.engine.sceneManager.openScenes } returns mutableListOf(scene, other)
        every { it.engine.sceneManager.currentScene } returns scene
        every { it.engine.serializer } returns Serializer()
    }

    private fun light(name: String) = GameObject(name).addComponent(Transform()).addComponent(PointLightComponent())

    private fun call(op: Operation<*>, args: String): OpResult =
        op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun ok(op: Operation<*>, args: String): JsonObject {
        val result = call(op, args)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
        return (result as OpResult.Ok).data.jsonObject
    }

    private fun failure(op: Operation<*>, args: String): String {
        val result = call(op, args)
        assertTrue(result is OpResult.Failed, "${op.id} $args: $result")
        return (result as OpResult.Failed).message
    }

    private fun selection(data: JsonObject) = data.getValue("selection").jsonArray.map { it.jsonPrimitive.content }

    private val select = EditorAutomationOps.select
    private val set = EditorAutomationOps.inspectorSet

    @Test
    fun Ops_AreListedForTheCliAndMcp() {
        assertSame(select, EditorOperations.find("editor.select"))
        assertSame(set, EditorOperations.find("editor.inspector.set"))
        assertEquals("editor_inspector_set", set.toolName)
    }

    @Test
    fun Select_ReplacesAddsAndRemoves_TheLastIsThePrimary() {
        assertEquals(listOf("Cube"), selection(ok(select, """{"entity":"Cube"}""")))
        assertEquals(listOf("Cube", "Lamp/Bulb"), selection(ok(select, """{"entity":"Lamp/Bulb","mode":"add"}""")))
        assertSame(bulb, scene.selectedGameObject)
        assertEquals(listOf("Lamp/Bulb"), selection(ok(select, """{"entities":["Cube"],"mode":"remove"}""")))
        assertEquals(listOf("Cube", "Lamp"), selection(ok(select, """{"entities":["Cube","Lamp"]}""")))
        assertEquals(emptyList<String>(), selection(ok(select, "{}")))
        assertEquals(0, undo.getUndoCount(), "Selecting is not an edit")
    }

    @Test
    fun Select_InAnotherScene_AndABadPathChangesNothing() {
        scene.selectedGameObject = cube
        assertEquals("Other", ok(select, """{"scene":"Other"}""").getValue("scene").jsonPrimitive.content)
        assertTrue(failure(select, """{"entities":["Lamp","Nope"]}""").contains("Nope"))
        assertSame(cube, scene.selectedGameObject)
        assertTrue(failure(select, """{"mode":"add"}""").contains("needs 'entity'"))
        assertTrue(failure(select, """{"entity":"Cube","mode":"toggle"}""").contains("'mode'"))
    }

    @Test
    fun InspectorSet_Transform_MovesTheSelection_OneUndoStep() {
        ok(select, """{"entities":["Cube","Lamp"]}""")
        val data = ok(set, """{"component":"Transform","fields":{"translation":"1,2,3","scale":[2,2,2]}}""")
        assertTrue(data.getValue("changed").jsonPrimitive.boolean)
        assertEquals(2, data.getValue("objects").jsonPrimitive.int)
        listOf(cube, lamp).forEach {
            assertEquals(Vector3f(1f, 2f, 3f), it.requireComponent<Transform>().translation)
            assertEquals(Vector3f(2f), it.requireComponent<Transform>().scale)
        }
        assertTrue(scene.isDirty)
        assertEquals(1, undo.getUndoCount())
        assertTrue(session.undo())
        assertEquals(Vector3f(), cube.requireComponent<Transform>().translation)
        assertEquals(Vector3f(1f), lamp.requireComponent<Transform>().scale)
        assertTrue(session.redo())
        assertEquals(Vector3f(1f, 2f, 3f), cube.requireComponent<Transform>().translation)
    }

    @Test
    fun InspectorSet_SameValues_ChangesNothing() {
        ok(select, """{"entity":"Cube"}""")
        val data = ok(set, """{"component":"Transform","fields":{"translation":"0,0,0"}}""")
        assertFalse(data.getValue("changed").jsonPrimitive.boolean)
        assertEquals(0, undo.getUndoCount())
        assertFalse(scene.isDirty)
    }

    @Test
    fun InspectorSet_ComponentFields_OnEveryObjectThatHasIt() {
        ok(select, """{"entities":["Cube","Lamp/Bulb","Lamp"]}""")
        ok(set, """{"component":"PointLightComponent","fields":{"intensity":4.5}}""")
        assertEquals(4.5f, lamp.requireComponent<PointLightComponent>().intensity)
        assertEquals(4.5f, bulb.requireComponent<PointLightComponent>().intensity)
        assertEquals(1, undo.getUndoCount(), "The primary and its copy are one undo step")
        session.undo()
        assertEquals(1f, lamp.requireComponent<PointLightComponent>().intensity)
        assertEquals(1f, bulb.requireComponent<PointLightComponent>().intensity)
    }

    @Test
    fun InspectorSet_Failures_NameWhatIsWrong() {
        assertTrue(failure(set, """{"component":"Transform","fields":{"scale":"1,1,1"}}""").contains("editor.select"))
        ok(select, """{"entity":"Cube"}""")
        val light = """{"component":"PointLightComponent","fields":{"intensity":2}}"""
        assertTrue(failure(set, light).contains("No component"))
        assertTrue(failure(set, """{"component":"Transform","fields":{"position":"1,1,1"}}""").contains("translation"))
        assertTrue(failure(set, """{"component":"Transform","fields":{"scale":"1,1"}}""").contains("x,y,z"))
        assertTrue(failure(set, """{"component":"Transform","fields":{}}""").contains("empty"))
        ok(select, """{"entity":"Lamp"}""")
        val unknown = """{"component":"PointLightComponent","fields":{"brightness":2}}"""
        assertTrue(failure(set, unknown).contains("intensity"))
        assertEquals(0, undo.getUndoCount())
    }
}
