package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.ClimbableComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.math.tan

/** He faces +Z, so his right is -X. */
class ClimbSideTest {
    private val dt = 1f / 60f
    private val world = BoxWorld()
    private val north = Vector3f(0f, 0f, 1f)
    private val right = Vector3f(-1f, 0f, 0f)
    private val left = Vector3f(1f, 0f, 0f)
    private val reach = ClimbTuning().sideReach

    private fun wall(kind: ClimbKind = ClimbKind.WALL, half: Float = 2f) =
        world.box("Wall", Vector3f(-half, 0f, 1f), Vector3f(half, 6f, 2f)).addComponent(ClimbableComponent(kind))

    private inner class Climber(queries: ScenePhysicsQueries = world) {
        val c = TraversalComponent()
        val body = SlidingBody(Vector3f(0f, 1f, 0.5f), Vector3f())
        private val step = TraversalStep(queries)

        init {
            step.update(c, body, input(Vector3f(), jump = true), dt)
            assertTrue(c.climbHold != null, "he climbs")
        }

        private fun input(move: Vector3f, jump: Boolean = false) =
            TraversalInput(north, 0f, grounded = jump, jumpPressed = jump, move = move)

        fun hold(move: Vector3f, seconds: Float): Vector3f {
            repeat((seconds * 60f).toInt()) { step.update(c, body, input(move), dt) }
            return Vector3f(body.position)
        }
    }

    @Test
    fun `the stick sideways takes him along the wall at 0_6 metres a second, to both ends and no farther`() {
        wall()
        val climber = Climber()
        assertEquals(-0.6f, climber.hold(right, 1f).x, 0.02f)
        assertEquals(TraversalComponent.WALL_SIDE, climber.c.pose)
        val atRight = climber.hold(right, 3f)
        assertEquals(-2f + reach, atRight.x, 0.015f)
        assertEquals(1f, atRight.y, 1e-4f, "level")
        assertEquals(1f - ClimbTuning().wallGap, atRight.z, 1e-4f, "off the wall")
        assertEquals(2f - reach, climber.hold(left, 6f).x, 0.015f)
        assertEquals(TraversalComponent.WALL_SIDE_LEFT, climber.c.pose)
        assertEquals(TraversalState.WALL_CLIMB, climber.c.state)
    }

    @Test
    fun `the stick slanting takes him up or down along the wall, as fast`() {
        wall()
        val slant = 0.6f / sqrt(2f)
        for (up in listOf(1f, -1f)) {
            val climber = Climber()
            val stick = Vector3f(-1f, 0f, up).normalize()
            val at = climber.hold(stick, 1f)
            assertEquals(-slant, at.x, 0.02f)
            assertEquals(1f + up * slant, at.y, 0.02f)
        }
    }

    @Test
    fun `at the end of the wall a slanting stick goes on up`() {
        wall()
        val climber = Climber()
        climber.hold(right, 4f)
        val at = climber.hold(Vector3f(-1f, 0f, 1f).normalize(), 1f)
        assertEquals(-2f + reach, at.x, 0.015f)
        assertTrue(at.y > 1.4f, "at $at")
        assertEquals("", climber.c.pose)
    }

    @Test
    fun `he stops where something stands out from the wall, where it may not be climbed, and where it is lower`() {
        fun stopsBefore(name: String, low: Vector3f, high: Vector3f, climbs: Boolean = false) {
            world.boxes.clear()
            wall(half = 1f)
            val next = world.box(name, low, high)
            if (climbs) next.addComponent(ClimbableComponent(ClimbKind.WALL))
            assertEquals(1f - reach, Climber().hold(left, 4f).x, 0.06f, name)
        }
        stopsBefore("Side wall", Vector3f(1f, 0f, -1f), Vector3f(2f, 6f, 2f), climbs = true)
        stopsBefore("Smooth wall", Vector3f(1f, 0f, 1f), Vector3f(3f, 6f, 2f))
        stopsBefore("Low wall", Vector3f(1f, 0f, 1f), Vector3f(3f, 2f, 2f), climbs = true)
    }

    @Test
    fun `a ladder has no sideways`() {
        wall(ClimbKind.LADDER)
        assertEquals(0f, Climber().hold(right, 1f).x, 1e-4f)
    }

    /** A wall whose face is at z = 1 up to x = -1, and from there turns away by [degrees]. */
    private class FoldedWall(degrees: Float) : ScenePhysicsQueries by BoxWorld() {
        private val wall = GameObject("Folded").addComponent(ClimbableComponent(ClimbKind.WALL))
        private val slope = tan(Math.toRadians(degrees.toDouble())).toFloat()

        override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? =
            listOfNotNull(hit(from, to, 0f), hit(from, to, slope)).minByOrNull { it.fraction }

        private fun hit(from: Vector3f, to: Vector3f, slope: Float): PhysicsHit? {
            fun depth(p: Vector3f) = p.z - 1f + slope * (p.x + 1f)
            val (a, b) = depth(from) to depth(to)
            if (a > 0f || b <= 0f) return null
            val share = a / (a - b)
            val at = Vector3f(from).lerp(to, share)
            val its = if (slope == 0f) at.x >= -1f else at.x < -1f
            return if (its) PhysicsHit(wall, at, Vector3f(-slope, 0f, -1f).normalize(), share) else null
        }
    }

    @Test
    fun `he follows a wall that turns a little, turning with it, and stops where it turns more`() {
        val follower = Climber(FoldedWall(15f))
        var turn = 0f
        repeat(300) {
            val before = follower.body.yaw
            follower.hold(right, 1f / 59f)
            turn = maxOf(turn, abs(follower.body.yaw - before))
        }
        val at = follower.body.position
        assertTrue(at.x < -2f, "round the fold: $at")
        assertEquals(Math.toRadians(15.0).toFloat(), abs(follower.body.yaw), 1e-3f)
        assertTrue(turn < 0.04f, "turns by $turn in a frame")
        assertEquals(-1f + reach, Climber(FoldedWall(30f)).hold(right, 4f).x, 0.015f)
    }
}
