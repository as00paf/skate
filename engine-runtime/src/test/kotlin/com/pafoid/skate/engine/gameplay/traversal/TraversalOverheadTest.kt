package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.ClimbableComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Poles, monkey bars and swing bars. */
class TraversalOverheadTest {
    private val dt = 1f / 60f
    private val world = BoxWorld().apply { box("Floor", Vector3f(-10f, -1f, -10f), Vector3f(10f, 0f, 10f)) }
    private val step = TraversalStep(world)
    private val north = Vector3f(0f, 0f, 1f)
    private val c = TraversalComponent()

    private fun input(grounded: Boolean, jump: Boolean = false, drop: Boolean = false, move: Vector3f = Vector3f(),
        speed: Float = 0f) =
        TraversalInput(north, speed, grounded = grounded, jumpPressed = jump, move = move, dropPressed = drop)

    /** 0.1 m square, its near face at z = 0.5, up to 4 m. */
    private fun pole() = world.box("Pole", Vector3f(-0.05f, 0f, 0.5f), Vector3f(0.05f, 4f, 0.6f))
        .addComponent(ClimbableComponent(ClimbKind.POLE))

    /** Monkey bars at 2.4 m from z = -1 to z = 5. */
    private fun bars() = world.box("Bars", Vector3f(-0.3f, 2.4f, -1f), Vector3f(0.3f, 2.5f, 5f))
        .addComponent(ClimbableComponent(ClimbKind.BARS))

    /** A bar across X at z = 1, 2.6 m up. */
    private fun swingBar() = world.box("Swing", Vector3f(-1f, 2.6f, 0.95f), Vector3f(1f, 2.66f, 1.05f))
        .addComponent(ClimbableComponent(ClimbKind.SWING))

    @Test
    fun Pole_JumpAtItClimbs_CrouchSlidesDownFast_JumpLeapsOffBackward() {
        pole()
        val b = SlidingBody(Vector3f(0f, 0f, 0f), Vector3f())
        assertEquals(TraversalEvent.STARTED, step.update(c, b, input(grounded = true, jump = true), dt))
        assertEquals(TraversalState.POLE, c.state)
        assertEquals("POLE", c.poseName)
        repeat(60) { step.update(c, b, input(grounded = false, move = north), dt) }
        val cycle = MoveClips.POLE
        assertEquals(cycle.travel.y / cycle.duration, b.position.y, 0.05f, "a second up at the pole clip's pace")
        val top = b.position.y
        c.climbTuning.poleSlideSpeed = 2f
        repeat(12) { step.update(c, b, input(grounded = false, drop = true), dt) }
        assertEquals("POLE_SLIDE", c.poseName)
        assertTrue(b.position.y > top - 2f * 12 * dt, "he gathers speed")
        val fast = b.position.y
        step.update(c, b, input(grounded = false, drop = true), dt)
        assertEquals(fast - 2f * dt, b.position.y, 1e-4f, "crouch slides down, it does not let go")
        assertTrue(c.active)
        assertEquals(TraversalEvent.FINISHED, step.update(c, b, input(grounded = false, jump = true), dt))
        assertFalse(b.kinematic)
        assertTrue(b.velocity.z < -1f && b.velocity.y > 1f, "leaps away from the pole and up: ${b.velocity}")
    }

    @Test
    fun Pole_SlidingDownReachesTheGroundAndLetsGo() {
        pole()
        val b = SlidingBody(Vector3f(0f, 0f, 0f), Vector3f())
        step.update(c, b, input(grounded = true, jump = true), dt)
        repeat(30) { step.update(c, b, input(grounded = false, move = north), dt) }
        var events = 0
        while (c.active && events++ < 200) step.update(c, b, input(grounded = false, drop = true), dt)
        assertFalse(c.active)
        assertEquals(0f, b.position.y, 1e-4f, "on the floor")
    }

    @Test
    fun Pole_IsCaughtInTheAir() {
        pole()
        val b = SlidingBody(Vector3f(0f, 1f, 0f), Vector3f(0f, 2f, 4f))
        assertEquals(TraversalEvent.STARTED, step.update(c, b, input(grounded = false, speed = 4f), dt))
        assertEquals(TraversalState.POLE, c.state)
    }

    @Test
    fun Bars_CaughtInAJump_StickMovesAlong_TheEndHolds_CrouchDrops() {
        bars()
        val b = SlidingBody(Vector3f(0f, 0.5f, 0f), Vector3f(0f, 3f, 0f))
        assertEquals(TraversalEvent.STARTED, step.update(c, b, input(grounded = false), dt))
        assertEquals(TraversalState.BARS, c.state)
        assertTrue(b.position.y < 0.6f, "still rising to them: ${b.position}")
        repeat(60) { step.update(c, b, input(grounded = false, move = north), dt) }
        assertEquals(c.overheadTuning.barsSpeed, b.position.z, 0.05f, "a second along at the bars' speed")
        assertEquals(2.4f - c.overheadTuning.handReach, b.position.y, 1e-4f, "hangs by the hands from their underside")
        repeat(300) { step.update(c, b, input(grounded = false, move = north), dt) }
        assertTrue(b.position.z in 4.5f..5f, "holds at the end of the bars: ${b.position}")
        assertEquals(TraversalEvent.FINISHED, step.update(c, b, input(grounded = false, drop = true), dt))
        assertFalse(b.kinematic)
    }

    @Test
    fun Swing_CaughtRunningIn_Swings_AndJumpReleasesWithItsSpeed() {
        swingBar()
        val b = SlidingBody(Vector3f(0f, 0.53f, 0.6f), Vector3f(0f, 1f, 5f))
        assertEquals(TraversalEvent.STARTED, step.update(c, b, input(grounded = false, speed = 5f), dt))
        assertEquals(TraversalState.SWING, c.state)
        assertEquals("SWING", c.poseName)
        val hold = requireNotNull(c.barHold) { "no bar hold" }
        assertTrue(hold.rate > 0f, "the run-up starts it swinging forward")
        var peak = 0f
        repeat(40) {
            step.update(c, b, input(grounded = false, move = north), dt)
            peak = maxOf(peak, hold.angle)
        }
        assertTrue(peak > 0.5f, "swings forward: $peak")
        assertEquals(c.overheadTuning.handReach, b.position.distance(hold.hands), 1e-3f,
            "the body stays at arm's length from the bar")
        var guard = 0
        while (hold.rate <= 0f && guard++ < 600) step.update(c, b, input(grounded = false, move = north), dt)
        assertEquals(TraversalEvent.FINISHED, step.update(c, b, input(grounded = false, jump = true), dt))
        assertTrue(b.velocity.z > 0f && b.velocity.y > 0f, "flies on forward and up: ${b.velocity}")
    }

    @Test
    fun Bars_LowFrontEnd_IsNotCaughtAsALedge() {
        bars()
        val b = SlidingBody(Vector3f(0f, 0.8f, -1.4f), Vector3f(0f, 0f, 4f))
        c.climb = false
        assertEquals(TraversalEvent.NONE, step.update(c, b, input(grounded = false, speed = 4f), dt), "${c.state}")
    }

    @Test
    fun Swing_WeakOneIsLeftWithItsOwnSpeed_AGoodOneLandsInReach() {
        val t = OverheadTuning()
        val still = BarHold(ClimbKind.SWING, Vector3f(0f, 2.6f, 0f), north, null)
        assertEquals(0f, SwingRelease.velocity(still, t).z, 1e-4f, "a still hang throws him nowhere")
        for (angle in listOf(0f, 0.4f, 0.8f, 1.2f, 1.6f)) {
            val hold = BarHold(ClimbKind.SWING, Vector3f(0f, 2.6f, 0f), north, null).also {
                it.angle = angle
                it.rate = 4f
            }
            val v = SwingRelease.velocity(hold, t)
            val fall = hold.feet(t.handReach).y
            val lands = hold.feet(t.handReach).z + v.z * (v.y + kotlin.math.sqrt(v.y * v.y + 2f * 9.81f * fall)) / 9.81f
            assertTrue(lands in 5f..10f, "let go at $angle he lands $lands m from the bar")
        }
    }

    @Test
    fun Swing_PendulumSettles_WithoutTheStick() {
        val hold = BarHold(ClimbKind.SWING, Vector3f(0f, 2f, 0f), north, null).also { it.angle = 1f }
        val t = OverheadTuning()
        repeat(60 * 20) { OverheadPlanner.swing(hold, 0f, t, dt) }
        assertTrue(kotlin.math.abs(hold.angle) < 0.1f, "damped: ${hold.angle}")
        hold.angle = 0f
        hold.rate = 0f
        repeat(30) { OverheadPlanner.swing(hold, 1f, t, dt) }
        assertTrue(hold.angle > 0f, "the stick pumps it toward its push")
    }

    @Test
    fun Overhead_NothingCaughtOnTheGroundOrAboveAPlainCeiling() {
        world.box("Ceiling", Vector3f(-1f, 2.4f, -1f), Vector3f(1f, 2.5f, 1f))
        assertNull(OverheadPlanner.find(Vector3f(0f, 0.3f, 0f), north, 0f, OverheadTuning(), Probe(world)))
        bars()
        assertNotNull(OverheadPlanner.find(Vector3f(0f, 0.3f, 3f), north, 0f, OverheadTuning(), Probe(world)))
        val b = SlidingBody(Vector3f(0f, 0f, 3f), Vector3f())
        assertEquals(TraversalEvent.NONE, step.update(c, b, input(grounded = true), dt),
            "standing under the bars: a jump catches them")
    }
}
