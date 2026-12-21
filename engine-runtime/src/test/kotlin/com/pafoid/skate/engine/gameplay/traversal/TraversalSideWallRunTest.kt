package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.TraversalComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TraversalSideWallRunTest {
    private val dt = 1f / 60f
    private val world = BoxWorld().apply {
        box("Floor", Vector3f(-10f, -1f, -10f), Vector3f(10f, 0f, 30f))
        // On the runner's right (-X when facing +Z), from z = 0 to z = 8, 3 m high.
        box("Wall", Vector3f(-1f, 0f, 0f), Vector3f(-0.5f, 3f, 8f))
    }
    private val step = TraversalStep(world)
    private val north = Vector3f(0f, 0f, 1f)
    private val c = TraversalComponent()

    private fun input(speed: Float = 7f, jump: Boolean = false, drop: Boolean = false) =
        TraversalInput(north, speed, grounded = false, jumpPressed = jump, dropPressed = drop)

    private fun start(b: SlidingBody) = assertEquals(TraversalEvent.STARTED, step.update(c, b, input(), dt))

    @Test
    fun SideWallRun_JumpingAlongAWall_RunsOnIt_Rising_ThenEndsWhenTheWallDoes() {
        val b = SlidingBody(Vector3f(0f, 0.8f, 1f), Vector3f(0f, 2f, 7f))
        start(b)
        assertEquals(TraversalState.WALL_RUN_SIDE, c.state)
        assertEquals("WALL_RUN_SIDE", c.poseName, "the wall on the right")
        step.update(c, b, input(), dt)
        assertTrue(b.velocity.y > 0f, "lifts as it starts: ${b.velocity}")
        var frames = 0
        while (c.active && frames++ < 300) step.update(c, b, input(), dt)
        assertFalse(c.active)
        assertTrue(b.position.z in 7f..8.5f, "ran to the wall's end: ${b.position}")
        assertTrue(b.velocity.z > 6f, "carries the run on: ${b.velocity}")
    }

    @Test
    fun SideWallRun_JumpKicksOffAwayFromTheWall_AndUp() {
        val b = SlidingBody(Vector3f(0f, 0.8f, 1f), Vector3f(0f, 2f, 7f))
        start(b)
        repeat(10) { step.update(c, b, input(), dt) }
        assertEquals(TraversalEvent.FINISHED, step.update(c, b, input(jump = true), dt))
        assertTrue(b.velocity.x > 3f && b.velocity.y > 4f, "away from the wall (+X) and up: ${b.velocity}")
        assertEquals(c.regrabDelay, c.regrabIn, 1e-5f, "not caught on the same wall at once")
    }

    @Test
    fun SideWallRun_EndsAtItsMaxTime() {
        val long = BoxWorld().apply { box("Wall", Vector3f(-1f, -5f, -50f), Vector3f(-0.5f, 30f, 50f)) }
        val s = TraversalStep(long)
        val b = SlidingBody(Vector3f(0f, 10f, 0f), Vector3f(0f, 0f, 7f))
        assertEquals(TraversalEvent.STARTED, s.update(c, b, input(), dt))
        var frames = 0
        while (c.active && frames++ < 600) s.update(c, b, input(), dt)
        assertEquals(c.sideWallRun.maxTime / dt, frames.toFloat(), 2f)
    }

    @Test
    fun SideWallRun_NotWhenSlow_FacingTheWall_OrOnTheGround() {
        val slow = SlidingBody(Vector3f(0f, 0.8f, 1f), Vector3f(0f, 0f, 2f))
        assertEquals(TraversalEvent.NONE, step.update(c, slow, input(speed = 2f), dt))
        val facing = SideWallRunPlanner.find(Vector3f(0f, 0.8f, 1f), Vector3f(-1f, 0f, 0f), 7f, c.sideWallRun,
            Probe(world))
        assertEquals(null, facing, "the wall ahead is not run along")
        val grounded = SlidingBody(Vector3f(0f, 0f, 1f), Vector3f(0f, 0f, 7f))
        assertEquals(TraversalEvent.NONE, step.update(c, grounded, TraversalInput(north, 7f, grounded = true,
            jumpPressed = false), dt))
    }
}
