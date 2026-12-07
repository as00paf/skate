package com.pafoid.skate.game.prefabs

import com.pafoid.skate.engine.animation.ik.IkPreset
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.ecs.components.IkTarget
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-39 (ANI-28 slice f): the board carries its IK sockets as `IkTarget` children. */
class SkateboardSocketsTest {

    private val board = Skateboard(`3dModel`("board.glb"))

    private fun socket(name: String) = board.children.single { it.name == name }

    private fun worldOf(name: String): Vector3f {
        val system = TransformSystem()
        system.updateTransform(board.getComponent<Transform>()!!)
        val transform = socket(name).getComponent<Transform>()!!
        system.updateTransform(transform)
        return transform.worldMatrix.getTranslation(Vector3f())
    }

    @Test
    fun `board has foot and grab sockets on the deck top, feet either side of the centre`() {
        val sockets = listOf(Skateboard.FRONT_FOOT, Skateboard.BACK_FOOT, Skateboard.NOSE_GRAB, Skateboard.TAIL_GRAB)
        sockets.forEach { assertNotNull(socket(it).getComponent<IkTarget>(), "$it is not an IkTarget") }
        val front = socket(Skateboard.FRONT_FOOT).getComponent<Transform>()!!.translation
        val back = socket(Skateboard.BACK_FOOT).getComponent<Transform>()!!.translation
        assertEquals(Vector3f(0f, 0.05f, Skateboard.FOOT_SPACING), front)
        assertEquals(Vector3f(0f, 0.05f, -Skateboard.FOOT_SPACING), back)
        assertTrue(socket(Skateboard.NOSE_GRAB).getComponent<Transform>()!!.translation.z > front.z, "nose grab ahead of the front foot")
        assertTrue(socket(Skateboard.TAIL_GRAB).getComponent<Transform>()!!.translation.z < back.z, "tail grab behind the back foot")
    }

    @Test
    fun `the Skater IK preset's foot chains target the board's foot sockets`() {
        val limbTargets = IkPreset.SKATER.chains.filter { it.kind == IkChainKind.LIMB && it.target.isNotEmpty() }.map { it.target }

        assertEquals(listOf(Skateboard.FRONT_FOOT, Skateboard.BACK_FOOT), limbTargets)
    }

    @Test
    fun `sockets follow the board when it moves and turns`() {
        Scene("S").addChild(board)
        val transform = board.getComponent<Transform>()!!
        transform.translation.set(3f, 1f, -2f)
        transform.rotation.y = 90f

        val front = worldOf(Skateboard.FRONT_FOOT)
        val back = worldOf(Skateboard.BACK_FOOT)

        // Yaw 90 turns the nose (+Z) toward +X: the front foot is ahead of the back foot along X, on the deck top.
        assertEquals(3f + Skateboard.FOOT_SPACING, front.x, 1e-4f)
        assertEquals(3f - Skateboard.FOOT_SPACING, back.x, 1e-4f)
        assertEquals(1.05f, front.y, 1e-4f)
        assertEquals(-2f, front.z, 1e-4f)
    }

    @Test
    fun `sockets survive a scene save and load`() {
        val scene = Scene("S").also { it.addChild(board) }
        val serializer = Serializer()

        val reloaded = serializer.decode<Scene>(serializer.encode(scene)).children.single()

        val front = reloaded.children.single { it.name == Skateboard.FRONT_FOOT }
        assertEquals("Front foot", front.getComponent<IkTarget>()!!.label)
        assertEquals(Skateboard.FOOT_SPACING, front.getComponent<Transform>()!!.translation.z, 1e-6f)
    }
}
