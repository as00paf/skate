package com.pafoid.skate.editor.commands.scene

import com.pafoid.skate.editor.commands.CommandCategory
import com.pafoid.skate.editor.commands.scene.placement.PlacementSpace
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.TerrainRuntime
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class PlacementCommandsTest {
    private val scene = Scene("Course")
    private val manager = GameObjectManager().also { it.init(scene) }
    private val serializer = Serializer()

    private val slopeModel = `3dModel`(
        mesh = listOf(
            MeshPart(
                vertices = floatArrayOf(-10f, -5f, -10f, 10f, 5f, -10f, 10f, 5f, 10f, -10f, -5f, 10f),
                indices = intArrayOf(0, 1, 2, 0, 2, 3),
            ),
        ),
    )

    private val cubeModel = `3dModel`(
        mesh = listOf(MeshPart(vertices = floatArrayOf(-0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f))),
    )

    private fun obj(name: String, at: Vector3f, model: `3dModel`? = null, parent: GameObject = scene) =
        GameObject(name).also {
            it.addComponent(Transform(Vector3f(at)))
            if (model != null) it.addComponent(RenderComponent(model = model))
            parent.addChild(it)
        }

    private fun GameObject.t() = requireComponent<Transform>()

    @Test
    fun Array_MakesCopiesOneStepApart_AndUndoRemovesThem() {
        val gate = obj("Gate", Vector3f(1f, 0f, 0f))
        gate.addChild(GameObject("Flag").also { it.addComponent(Transform()) })
        val step = ArrayStep(3, Vector3f(0f, 0f, 5f), rotation = Vector3f(0f, 10f, 0f), scale = Vector3f(2f, 1f, 1f))
        val command = ArrayCommand(listOf(gate), step, scene, manager) { it.copy(serializer) }

        command.execute()

        assertEquals(listOf("Gate", "Gate (1)", "Gate (2)", "Gate (3)"), scene.children.map { it.name })
        val third = command.copies[2]
        assertEquals(Vector3f(1f, 0f, 15f), third.t().translation)
        assertEquals(30f, third.t().rotation.y, 1e-4f)
        assertEquals(8f, third.t().scale.x, 1e-4f)
        assertEquals(listOf("Flag"), third.children.map { it.name }, "children are copied")
        assertEquals(listOf(gate) + command.copies, scene.selectedGameObjects)
        assertEquals(Vector3f(1f, 0f, 0f), gate.t().translation, "the original does not move")

        command.undo()
        assertEquals(listOf("Gate"), scene.children.map { it.name })

        command.execute()
        assertEquals(4, scene.children.size)
        assertTrue(command.copies.all { it.parent === scene })
        assertEquals(CommandCategory.UNDOABLE, command.getCategory())
    }

    @Test
    fun Array_OfTwoSiblings_KeepsEachRunAfterItsOriginal() {
        val a = obj("A", Vector3f())
        val b = obj("B", Vector3f())
        val step = ArrayStep(2, Vector3f(1f, 0f, 0f))
        val command = ArrayCommand(listOf(a, b), step, scene, manager) { it.copy(serializer) }

        command.execute()

        assertEquals(listOf("A", "A (1)", "A (2)", "B", "B (1)", "B (2)"), scene.children.map { it.name })
    }

    @Test
    fun Drop_PutsTheBottomOnASlope_KeepingRotation() {
        obj("Slope", Vector3f(), slopeModel)
        val gate = obj("Gate", Vector3f(4f, 10f, 0f), cubeModel).also { it.t().rotation.set(0f, 45f, 0f) }

        val command = DropToSurfaceCommand.plan(scene, listOf(gate))
        command.execute()

        assertEquals(1, command.moved)
        assertEquals(2.5f, gate.t().translation.y, 1e-3f)
        assertEquals(4f, gate.t().translation.x, 1e-4f)
        assertEquals(45f, gate.t().rotation.y, 1e-4f)

        command.undo()
        assertEquals(10f, gate.t().translation.y, 1e-4f)
    }

    private fun hills(at: Vector3f, streaming: TerrainStreaming) = TerrainComponent(
        sizeMetres = 64f, chunkQuads = 16, recipe = TerrainPreset.ROLLING_HILLS.recipe(), streaming = streaming,
        seedName = "hills",
    ).also { obj("Hills", at).addComponent(it) }

    @ParameterizedTest
    @EnumSource(TerrainStreaming::class, names = ["OFF", "ON"])
    fun Drop_LandsOnATerrainThatIsNotBuiltYet(streaming: TerrainStreaming) {
        val terrain = hills(Vector3f(100f, 7f, 0f), streaming)
        val built = TerrainRuntime().also { it.ensureBuilt(terrain.key(5L).copy(streamed = false), parallel = false) }
        val ground = 7f + built.heightField.orFail().heightAt(10.3f, -20.6f)
        val gate = obj("Gate", Vector3f(110.3f, 200f, -20.6f), cubeModel)
        val beside = obj("Beside", Vector3f(100f, 200f, 40f), cubeModel)

        val command = DropToSurfaceCommand.plan(scene, listOf(gate, beside), projectSeed = 5L)
        command.execute()

        assertEquals(ground + 0.5f, gate.t().translation.y, 1e-3f)
        assertEquals(listOf(beside), command.missed, "past the edge of the terrain")
    }

    @Test
    fun Drop_TakesTheHigherOfTheTerrainAndAMesh() {
        val terrain = hills(Vector3f(), TerrainStreaming.OFF).also { it.recipe = TerrainPreset.FLAT.recipe() }
        obj("Slope", Vector3f(), slopeModel)
        val high = obj("High", Vector3f(4f, 10f, 0f), cubeModel)
        val low = obj("Low", Vector3f(-4f, 10f, 0f), cubeModel)

        DropToSurfaceCommand.plan(scene, listOf(high, low)).execute()
        assertEquals(2.5f, high.t().translation.y, 1e-3f)
        assertEquals(0.5f, low.t().translation.y, 1e-3f)

        terrain.enabled = false
        DropToSurfaceCommand.plan(scene, listOf(low)).execute()
        assertEquals(-1.5f, low.t().translation.y, 1e-3f, "a disabled terrain is no ground")
    }

    @Test
    fun Drop_LiftsASunkObject_AndLandsOnBoxColliders() {
        obj("Ground", Vector3f(0f, -1f, 0f)).addComponent(BoxCollider3D(halfExtents = Vector3f(10f, 1f, 10f)))
        val rock = obj("Rock", Vector3f(0f, -0.2f, 0f), cubeModel)

        DropToSurfaceCommand.plan(scene, listOf(rock)).execute()

        assertEquals(0.5f, rock.t().translation.y, 1e-3f)
    }

    @Test
    fun Drop_NeverLandsOnTheOtherDroppedObjects_AndReportsMisses() {
        obj("Slope", Vector3f(), slopeModel)
        val low = obj("Low", Vector3f(0f, 3f, 0f), cubeModel)
        val high = obj("High", Vector3f(0f, 6f, 0f), cubeModel)
        val far = obj("Far", Vector3f(100f, 3f, 0f), cubeModel)

        val command = DropToSurfaceCommand.plan(scene, listOf(low, high, far))
        command.execute()

        assertEquals(0.5f, low.t().translation.y, 1e-3f)
        assertEquals(0.5f, high.t().translation.y, 1e-3f)
        assertEquals(listOf(far), command.missed)
        assertEquals(3f, far.t().translation.y)
    }

    @Test
    fun Drop_OfAChild_WritesItsLocalPosition() {
        obj("Slope", Vector3f(), slopeModel)
        val parent = obj("Course", Vector3f(0f, 5f, 0f))
        val child = obj("Marker", Vector3f(2f, 3f, 0f), cubeModel, parent)

        DropToSurfaceCommand.plan(scene, listOf(child)).execute()

        assertEquals(-3.5f, child.t().translation.y, 1e-3f)
        assertEquals(2f, child.t().translation.x, 1e-4f)
        assertEquals(1.5f, PlacementSpace.worldPosition(child).y, 1e-3f)
    }

    @Test
    fun Drop_OfAParentAndItsChild_MovesThemTogether() {
        obj("Ground", Vector3f(0f, -1f, 0f)).addComponent(BoxCollider3D(halfExtents = Vector3f(10f, 1f, 10f)))
        val parent = obj("Course", Vector3f(0f, 5f, 0f))
        val child = obj("Marker", Vector3f(0f, 3f, 0f), cubeModel, parent)

        val command = DropToSurfaceCommand.plan(scene, listOf(parent, child))
        command.execute()

        assertEquals(1, command.moved)
        assertEquals(3f, child.t().translation.y, "the child keeps its place under the parent")
        assertEquals(0.5f, PlacementSpace.worldPosition(child).y, 1e-3f)
    }

    @Test
    fun Drop_LeavesARestingObjectOut() {
        obj("Slope", Vector3f(), slopeModel)
        val rock = obj("Rock", Vector3f(0f, 0.5f, 0f), cubeModel)

        val command = DropToSurfaceCommand.plan(scene, listOf(rock))

        assertEquals(0, command.moved)
        assertEquals(emptyList<GameObject>(), command.missed)
    }

    @Test
    fun Align_SpreadsEvenly_AndFacesAlongThePath() {
        val posts = (0 until 5).map { obj("Post $it", Vector3f(50f, 0f, 0f)) }
        val path = listOf(Vector3f(0f, 0f, 0f), Vector3f(10f, 0f, 0f), Vector3f(10f, 0f, 10f))

        val command = AlignAlongPathCommand.plan(posts, path, faceAlong = true).orFail()
        command.execute()

        val xs = posts.map { it.t().translation }
        assertEquals(Vector3f(0f, 0f, 0f), xs[0])
        assertEquals(Vector3f(5f, 0f, 0f), xs[1])
        assertEquals(Vector3f(10f, 0f, 0f), xs[2])
        assertEquals(Vector3f(10f, 0f, 5f), xs[3])
        assertEquals(Vector3f(10f, 0f, 10f), xs[4])
        assertEquals(90f, posts[0].t().rotation.y, 1e-3f, "+Z turned towards +X")
        assertEquals(0f, posts[4].t().rotation.y, 1e-3f, "+Z along +Z")

        command.undo()
        assertTrue(posts.all { it.t().translation == Vector3f(50f, 0f, 0f) && it.t().rotation.y == 0f })
    }

    @Test
    fun Align_UnderAParent_UsesItsSpace() {
        val parent = obj("Fence", Vector3f(0f, 0f, 100f))
        val post = obj("Post", Vector3f(), parent = parent)

        val path = listOf(Vector3f(1f, 2f, 3f), Vector3f(9f, 2f, 3f))
        AlignAlongPathCommand.plan(listOf(post), path, faceAlong = false).orFail().execute()

        assertEquals(Vector3f(1f, 2f, -97f), post.t().translation)
    }

    @Test
    fun Align_NeedsTwoPoints() {
        val post = obj("Post", Vector3f())
        assertNull(AlignAlongPathCommand.plan(listOf(post), listOf(Vector3f()), faceAlong = true))
        val path = listOf(Vector3f(), Vector3f(1f, 0f, 0f))
        assertNotNull(AlignAlongPathCommand.plan(listOf(post), path, faceAlong = true))
    }

    @Test
    fun CopiesOfCopies_AreNumberedNotNested() {
        val gate = obj("Gate", Vector3f())
        val copy = { go: GameObject -> go.copy(serializer) }
        fun duplicate(original: GameObject): GameObject {
            val command = DuplicateGameObjectCommand(original, scene, manager, copy = copy)
            command.execute()
            return command.gameObject.orFail()
        }

        val second = duplicate(duplicate(gate))
        ArrayCommand(listOf(second), ArrayStep(2, Vector3f(1f, 0f, 0f)), scene, manager, copy).execute()
        duplicate(gate)

        val names = scene.children.map { it.name }
        assertEquals(setOf("Gate") + (1..5).map { "Gate ($it)" }, names.toSet())
        assertEquals(6, names.size, "$names")
    }

    @Test
    fun Duplicate_UsesTheGivenStep() {
        val gate = obj("Gate", Vector3f(1f, 0f, 0f)).also { it.t().rotation.y = 10f }
        val offset = Vector3f(0f, 0f, 4f)
        val turn = Vector3f(0f, 15f, 0f)
        val command = DuplicateGameObjectCommand(gate, scene, manager, offset, turn) { it.copy(serializer) }

        command.execute()

        val copy = command.gameObject.orFail()
        assertEquals(Vector3f(1f, 0f, 4f), copy.t().translation)
        assertEquals(25f, copy.t().rotation.y, 1e-4f)
        command.undo()
        assertEquals(listOf("Gate"), scene.children.map { it.name })
    }
}
