package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.TraversalComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TraversalRefusalTest {

    private val world = BoxWorld().apply { box("Floor", Vector3f(-20f, -1f, -20f), Vector3f(20f, 0f, 20f)) }
    private val step = TraversalStep(world)

    /** Its near face is at z = 3. */
    private fun block(height: Float, depth: Float = 0.4f, halfWidth: Float = 4f) =
        world.box("Block", Vector3f(-halfWidth, 0f, 3f), Vector3f(halfWidth, height, 3f + depth))

    /** One jump press [distance] from the block; the refused move and reason, null when nothing was refused. */
    private fun press(
        distance: Float,
        c: TraversalComponent = TraversalComponent(),
        yawDegrees: Float = 0f,
        speed: Float = 0f,
        jump: Boolean = true,
    ): String? {
        val yaw = Math.toRadians(yawDegrees.toDouble()).toFloat()
        val forward = Vector3f(sin(yaw), 0f, cos(yaw))
        val body = SlidingBody(Vector3f(0f, 0f, 3f - distance), Vector3f(forward).mul(speed))
        val move = if (speed > 0f) forward else Vector3f()
        val input = TraversalInput(forward, speed, grounded = true, jumpPressed = jump, move = move)
        step.update(c, body, input, 1f / 60f)
        return c.refusal?.let { "${it.move} ${it.reason}" }
    }

    @Test
    fun APressAtAnObstacle_SaysWhyItWasNotTaken() {
        block(height = 3f)
        assertEquals("GRAB TOO_HIGH", press(0.5f))
        world.boxes.removeLast()

        block(height = 2f)
        assertEquals("GRAB TOO_FAR", press(1.1f))
        assertEquals("GRAB ANGLE", press(0.35f, yawDegrees = 50f))
        assertEquals("WALL_RUN TOO_SLOW", press(1.1f, speed = 2f))
        world.boxes.removeLast()

        block(height = 2f, halfWidth = 0.1f)
        assertEquals("GRAB TOO_NARROW", press(0.4f))
        world.boxes.removeLast()

        block(height = 1f, depth = 3f)
        assertEquals("VAULT TOO_DEEP", press(0.8f))
        world.boxes.removeLast()
    }

    @Test
    fun ALowRoofOverTheEdge_IsNoHeadroom() {
        block(height = 1f)
        world.box("Beam", Vector3f(-4f, 1.1f, 3.05f), Vector3f(4f, 2.5f, 3.2f))
        assertEquals("VAULT NO_HEADROOM", press(0.8f), "a beam over the edge")
        world.boxes.removeLast()
        world.box("Roof", Vector3f(-4f, 1.3f, 2.5f), Vector3f(4f, 4f, 6f))
        assertEquals("VAULT NO_HEADROOM", press(0.8f), "a thick roof over all of it")
    }

    @Test
    fun NothingAhead_ADisabledMove_OrNoPress_IsNotARefusal() {
        assertNull(press(0.8f), "open ground")
        block(height = 3f)
        assertNull(press(0.5f, jump = false), "no press")
        assertNull(press(0.5f, TraversalComponent(ledge = false)), "ledges are off")
    }

    @Test
    fun AMoveThatStarts_LeavesNoRefusal() {
        val c = TraversalComponent()
        block(height = 2f)
        assertEquals("GRAB TOO_FAR", press(1.1f, c))
        assertNull(press(0.4f, c))
        assertEquals(TraversalState.GRAB, c.state)
    }

    @Test
    fun ARunIntoABlockedVault_IsRefusedWithoutAPress() {
        block(height = 1f)
        world.box("Post", Vector3f(0.15f, 0f, 3.7f), Vector3f(0.35f, 2f, 3.9f))
        val c = TraversalComponent()
        assertEquals("VAULT BLOCKED", press(0.8f, c, speed = 6f, jump = false))
        assertFalse(c.refusal?.pressed == true)
        assertEquals("VAULT BLOCKED", press(0.8f, c, speed = 6f))
        assertTrue(c.refusal?.pressed == true)
    }

    @Test
    fun ASwimmersJumpAtAHighEdge_IsTooHigh() {
        val c = TraversalComponent()
        val input = TraversalInput(Vector3f(0f, 0f, 1f), speed = 0f, grounded = false, jumpPressed = true)
        val body = SlidingBody(Vector3f(0f, 0f, 2.6f), Vector3f())
        for (height in listOf(2f, 4f)) {
            block(height)
            step.climbOut(c, body, input, minHeight = 0.5f, maxHeight = 1.5f)
            assertEquals(TraversalState.CLIMB_UP, c.refusal?.move, "$height m")
            assertEquals(MoveRefusalReason.TOO_HIGH, c.refusal?.reason, "$height m")
            world.boxes.removeLast()
        }
    }
}
