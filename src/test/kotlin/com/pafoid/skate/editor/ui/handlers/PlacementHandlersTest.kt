package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.scene.ArrayStep
import com.pafoid.skate.editor.events.PlacementAction
import com.pafoid.skate.editor.events.ViewportAction.Duplicate
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.getComponent
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Ctrl+D repeat and the Placement window's requests, through the editor's handlers. */
class PlacementHandlersTest {
    private val scene = Scene("Course")
    private val events = EventSystem()
    private val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
    private val scenes = mockk<SceneManager>(relaxed = true) { every { currentScene } returns scene }
    private val engine = mockk<Engine>(relaxed = true) {
        every { eventSystem } returns events
        every { sceneManager } returns scenes
        every { gameObjectManager } returns GameObjectManager().also { it.init(scene) }
        every { serializer } returns Serializer()
    }
    private val session = EditorSession(engine, mockk(relaxed = true), undo)

    private fun obj(name: String, at: Vector3f, model: `3dModel`? = null) = GameObject(name).also {
        it.addComponent(Transform(Vector3f(at)))
        if (model != null) it.addComponent(RenderComponent(model = model))
        scene.addChild(it)
    }

    private fun GameObject.t() = getComponent<Transform>()!!

    private inline fun <reified T : Any> relaxed(): T = mockk(relaxed = true)

    @Test
    fun CtrlD_AfterMovingTheCopy_RepeatsTheMove() {
        ViewportActionHandler(engine, undo, relaxed(), relaxed(), relaxed(), relaxed(), session).init()
        val gate = obj("Gate", Vector3f())

        events.publish(Duplicate(gate))
        val first = scene.selectedGameObject!!
        assertEquals(Vector3f(1f, 0f, 0f), first.t().translation, "a plain duplicate")
        first.t().translation.set(0f, 0f, 8f)

        events.publish(Duplicate(first))
        val second = scene.selectedGameObject!!
        assertEquals(Vector3f(0f, 0f, 16f), second.t().translation)

        events.publish(Duplicate(second))
        assertEquals(Vector3f(0f, 0f, 24f), scene.selectedGameObject!!.t().translation)
        assertEquals(4, scene.children.size)

        undo.undo()
        assertEquals(3, scene.children.size, "each repeat is one undo step")
    }

    @Test
    fun PlacementEvents_ArrayThenDrop_AreTwoUndoSteps() {
        PlacementActionHandler(events, session)
        val slope = `3dModel`(
            mesh = listOf(
                MeshPart(
                    vertices = floatArrayOf(-50f, -25f, -50f, 50f, 25f, -50f, 50f, 25f, 50f, -50f, -25f, 50f),
                    indices = intArrayOf(0, 1, 2, 0, 2, 3),
                ),
            ),
        )
        obj("Slope", Vector3f(), slope)
        val gateModel = `3dModel`(mesh = listOf(MeshPart(vertices = floatArrayOf(-1f, 0f, -0.1f, 1f, 2f, 0.1f))))
        val gate = obj("Gate", Vector3f(0f, 30f, 0f), gateModel)

        events.publish(PlacementAction.Array(listOf(gate), ArrayStep(3, Vector3f(4f, 0f, 0f))))
        val gates = scene.selectedGameObjects
        assertEquals(4, gates.size)
        gates.drop(1).forEach { copy -> verify { scenes.resolveReferences(copy) } } // the copies' meshes are loaded

        events.publish(PlacementAction.DropToSurface(gates))
        // The slope is y = x / 2; each gate's bottom (its pivot) rests on it.
        assertEquals(listOf(0f, 2f, 4f, 6f), gates.map { it.t().translation.y })
        assertEquals(2, undo.getUndoCount())

        undo.undo()
        assertEquals(30f, gates[3].t().translation.y)
        undo.undo()
        assertEquals(listOf("Slope", "Gate"), scene.children.map { it.name })
    }

    @Test
    fun PlacementEvents_AlignAlongPath() {
        PlacementActionHandler(events, session)
        val posts = (0 until 3).map { obj("Post $it", Vector3f()) }

        val path = listOf(Vector3f(0f, 0f, 0f), Vector3f(0f, 0f, 10f))
        events.publish(PlacementAction.AlignAlongPath(posts, path, faceAlong = false))

        assertEquals(listOf(0f, 5f, 10f), posts.map { it.t().translation.z })
        assertEquals(1, undo.getUndoCount())
    }
}
