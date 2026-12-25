package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.scene.ArrayStep
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.SceneObjects
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.terrain.TerrainBrush
import com.pafoid.skate.editor.terrain.TerrainEditRecorder
import com.pafoid.skate.editor.terrain.TerrainTool
import com.pafoid.skate.editor.ui.windows.scene.PlacementTools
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
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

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

    private fun GameObject.t() = requireComponent<Transform>()

    private inline fun <reified T : Any> relaxed(): T = mockk(relaxed = true)

    @Test
    fun CtrlD_AfterMovingTheCopy_RepeatsTheMove() {
        val objects = SceneObjects(session, relaxed(), { null })
        val gate = obj("Gate", Vector3f())

        objects.duplicate(gate)
        val first = scene.selectedGameObject.orFail()
        assertEquals(Vector3f(1f, 0f, 0f), first.t().translation, "a plain duplicate")
        first.t().translation.set(0f, 0f, 8f)

        objects.duplicate(first)
        val second = scene.selectedGameObject.orFail()
        assertEquals(Vector3f(0f, 0f, 16f), second.t().translation)

        objects.duplicate(second)
        assertEquals(Vector3f(0f, 0f, 24f), scene.selectedGameObject.orFail().t().translation)
        assertEquals(4, scene.children.size)

        undo.undo()
        assertEquals(3, scene.children.size, "each repeat is one undo step")
    }

    @Test
    fun PlacementTools_ArrayThenDrop_AreTwoUndoSteps() {
        val tools = PlacementTools(session)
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

        tools.array(listOf(gate), ArrayStep(3, Vector3f(4f, 0f, 0f)))
        val gates = scene.selectedGameObjects
        assertEquals(4, gates.size)
        gates.drop(1).forEach { copy -> verify { scenes.resolveReferences(copy) } }

        tools.dropToSurface(gates)
        assertEquals(listOf(0f, 2f, 4f, 6f), gates.map { it.t().translation.y })
        assertEquals(2, undo.getUndoCount())

        undo.undo()
        assertEquals(30f, gates[3].t().translation.y)
        undo.undo()
        assertEquals(listOf("Slope", "Gate"), scene.children.map { it.name })
    }

    @Test
    fun PlacementTools_Drop_LandsOnTheTerrainOfTheView_WithItsUnsavedStrokes() {
        val terrain = TerrainComponent(sizeMetres = 32f, chunkQuads = 16, recipe = TerrainPreset.FLAT.recipe())
        val ground = obj("Ground", Vector3f(0f, 1f, 0f)).addComponent(terrain)
        val runtime = terrain.runtime.also { it.ensureBuilt(terrain.key(0L), parallel = false) }
        TerrainBrush.sculpt(runtime, TerrainTool.RAISE, 0f, 0f, 6f, 1f, 1f, 0f, TerrainEditRecorder())
        val hill = runtime.heightField.orFail().heightAt(0f, 0f)
        assertTrue(hill > 0.1f, "raised by $hill on ${ground.name}")
        val rock = obj("Rock", Vector3f(0f, 20f, 0f))

        PlacementTools(session).dropToSurface(listOf(rock))

        assertEquals(1f + hill, rock.t().translation.y, 1e-3f)
        undo.undo()
        assertEquals(20f, rock.t().translation.y)
    }

    @Test
    fun PlacementTools_AlignAlongPath() {
        val tools = PlacementTools(session)
        val posts = (0 until 3).map { obj("Post $it", Vector3f()) }

        val path = listOf(Vector3f(0f, 0f, 0f), Vector3f(0f, 0f, 10f))
        tools.alignAlongPath(posts, path, faceAlong = false)

        assertEquals(listOf(0f, 5f, 10f), posts.map { it.t().translation.z })
        assertEquals(1, undo.getUndoCount())
    }
}
