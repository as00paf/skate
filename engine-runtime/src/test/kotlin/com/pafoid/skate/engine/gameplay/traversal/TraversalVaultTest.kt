package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.physics3d.IkProbes
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TraversalVaultTest {

    private val dt = 1f / 60f
    private val world = BoxWorld().apply { box("Floor", Vector3f(-10f, -1f, -10f), Vector3f(10f, 0f, 10f)) }
    /** Near face at z = 3, 1 m high, 0.4 m deep. */
    private val box = world.box("Box", Vector3f(-2f, 0f, 3f), Vector3f(2f, 1f, 3.4f))
    private val step = TraversalStep(world)
    private val north = Vector3f(0f, 0f, 1f)

    private class Run(val body: SlidingBody) {
        val events = ArrayList<TraversalEvent>()
        var startedAt = Float.NaN
        var maxY = 0f
        /** Only while the feet were over the box's top. */
        var lowestOverTop = Float.MAX_VALUE
        var midMoveKinematic = false
        val started: Boolean get() = TraversalEvent.STARTED in events
    }

    /** Until the move ends, or just short of the box when nothing started. */
    private fun run(c: TraversalComponent = TraversalComponent(), speed: Float, jump: (Float) -> Boolean = { false }): Run {
        val r = Run(SlidingBody(Vector3f(), Vector3f(0f, 0f, speed)))
        repeat(600) {
            val b = r.body
            val input = TraversalInput(north, b.speed, grounded = !b.kinematic, jumpPressed = jump(b.position.z))
            val z = b.position.z
            val e = step.update(c, b, input, dt)
            r.events += e
            if (e == TraversalEvent.STARTED) r.startedAt = z
            if (e == TraversalEvent.MOVING) r.midMoveKinematic = r.midMoveKinematic || b.kinematic
            r.maxY = maxOf(r.maxY, b.position.y)
            if (b.position.z in 3.02f..3.38f) r.lowestOverTop = minOf(r.lowestOverTop, b.position.y)
            if (e == TraversalEvent.FINISHED) return r
            b.integrate(dt)
            if (!c.active && b.position.z > 2.9f) return r
        }
        return r
    }

    @Test
    fun `jump near a box vaults`() {
        val r = run(speed = 2f) { z -> z in 2.1f..2.3f }
        assertTrue(r.started, "the jump near the box starts a vault")
        assertTrue(r.startedAt in 2.1f..2.3f)
        assertEquals(TraversalEvent.FINISHED, r.events.last())

        val far = run(speed = 2f) { z -> z in 0.5f..0.7f }
        assertFalse(far.started, "a jump far from the box is a plain jump")
    }

    @Test
    fun `auto-vault only at run speed`() {
        assertFalse(run(speed = 2f).started, "walking into the box without a jump does not vault")
        val running = run(speed = 6f)
        assertTrue(running.started, "running into it does")
        assertTrue(running.startedAt in 1.7f..2.44f, "inside the vault's contact band: ${running.startedAt}")
        assertFalse(run(TraversalComponent(autoVault = false), speed = 6f).started, "auto vault off: only the jump vaults")
        assertFalse(run(TraversalComponent(vault = false), speed = 6f) { true }.started, "vault off: never")
    }

    @Test
    fun `the body ends beyond the box, over its top on the way`() {
        val r = run(speed = 6f)
        val end = r.body.position
        assertTrue(end.z > 3.4f, "lands behind the box's far face: $end")
        assertEquals(0f, end.y, 1e-3f, "on the floor")
        assertTrue(r.maxY > 1f, "the feet pass above the 1 m top")
        assertTrue(r.lowestOverTop >= 1f, "never through the top: ${r.lowestOverTop}")
        assertTrue(r.midMoveKinematic, "kinematic while the move plays")
        assertFalse(r.body.kinematic, "dynamic again after it")
    }

    @Test
    fun `velocity is kept on exit`() {
        listOf(6f, 7.5f, 2f).forEach { speed ->
            val r = run(speed = speed) { z -> z in 2.1f..2.3f }
            assertTrue(r.started, "$speed m/s")
            assertEquals(speed, r.body.velocity.z, 1e-4f, "leaves at the run-up speed")
            assertEquals(0f, r.body.velocity.x, 1e-4f)
            assertEquals(0f, r.body.velocity.y, 1e-4f)
        }
    }

    @Test
    fun `a blocked path refuses`() {
        world.box("Post", Vector3f(0.15f, 0f, 3.7f), Vector3f(0.35f, 2f, 3.9f))
        val c = TraversalComponent()
        val r = run(c, speed = 6f)
        assertFalse(r.started)
        assertTrue(TraversalEvent.REFUSED in r.events)
        assertEquals(VaultRefusal.BLOCKED, c.lastRefusal)
        assertFalse(r.body.kinematic)

        world.boxes.removeLast()
        assertTrue(run(speed = 6f).started, "the same run vaults once the post is gone")
    }

    /** Metres in each frame of a vault started at [from] and [speed]. */
    private fun steps(speed: Float, from: Float): List<Float> {
        val c = TraversalComponent()
        val body = SlidingBody(Vector3f(0f, 0f, from), Vector3f(0f, 0f, speed))
        val at = arrayListOf(body.position.z)
        step.update(c, body, TraversalInput(north, speed, grounded = true, jumpPressed = true), dt)
        while (c.active) {
            at += body.position.z
            step.update(c, body, TraversalInput(north, speed, grounded = false, jumpPressed = false), dt)
        }
        body.integrate(dt)
        at += body.position.z
        return at.zipWithNext { a, b -> b - a }
    }

    @Test
    fun Vault_KeepsTheSpeedOfTheRun_InEveryFrame() {
        listOf(3f to 2.2f, 6f to 2f, 8f to 1.5f).forEach { (speed, from) ->
            steps(speed, from).forEach { assertEquals(speed * dt, it, 1e-3f, "$speed m/s") }
        }
    }

    @Test
    fun Vault_LandsFartherOut_WhenHeRuns_AndHasTheRoom() {
        fun landing(speed: Float) = steps(speed, 2.2f).sum() + 2.2f
        assertEquals(3.8f, landing(1f), 0.1f)
        assertEquals(3.4f + 8f * TraversalBands().vaultRunOut, landing(8f), 0.2f)
        world.box("Next", Vector3f(-2f, 0f, 5.4f), Vector3f(2f, 1f, 5.8f))
        assertEquals(5.4f - TraversalBands().vaultContactDistance, landing(8f), 0.15f, "room to vault the next box")
    }

    @Test
    fun `the hands plant on the top at the plant and let go around it`() {
        val reading = TraversalSensor(IkProbes(world)).classify(Vector3f(0f, 0f, 2.2f), north)
        assertEquals(TraversalMove.VAULT, reading.move)
        val feet = Vector3f(0f, 0f, 2.2f)
        val probe = Probe(world, -1, null)
        val plan = VaultPlanner.plan(VaultRun(feet, 3f), reading, VaultTuning(), null, probe).plan.orFail()
        listOf(plan.leftHand, plan.rightHand).forEach { hand ->
            assertEquals(1f, hand.y, 1e-3f, "on the top")
            assertTrue(hand.z in 3f..3.4f)
        }
        assertTrue(plan.leftHand.x > plan.rightHand.x, "left hand on the left (facing +Z, left is +X)")
        assertEquals(1f, VaultPlanner.handWeight(plan, plan.plantTime))
        assertEquals(0f, VaultPlanner.handWeight(plan, 0f))
        assertEquals(0f, VaultPlanner.handWeight(plan, plan.duration))
        assertEquals(box, plan.obstacle)
    }

    @Test
    fun `in the air nothing starts, and reset forgets the move`() {
        val c = TraversalComponent()
        val b = SlidingBody(Vector3f(0f, 0f, 2.2f), Vector3f(0f, 0f, 6f))
        assertEquals(TraversalEvent.NONE, step.update(c, b, TraversalInput(north, 6f, grounded = false, jumpPressed = true), dt))
        assertEquals(TraversalEvent.STARTED, step.update(c, b, TraversalInput(north, 6f, grounded = true, jumpPressed = true), dt))
        assertTrue(c.active)
        c.reset()
        assertFalse(c.active)
        assertNull(c.plan)
    }

    @Test
    fun `bands edited out of order are made valid for the sensor`() {
        val wild = TraversalBands().apply { stepMaxHeight = 2f; vaultMaxHeight = 1f; ledgeMaxHeight = 0.5f; reach = -1f; holdFrames = -3 }
        val fixed = wild.sanitized()
        assertTrue(fixed.stepMaxHeight < fixed.vaultMaxHeight && fixed.vaultMaxHeight <= fixed.ledgeMaxHeight)
        assertTrue(fixed.reach > 0f)
        assertEquals(0, fixed.holdFrames)
        assertEquals(TraversalBands(), TraversalBands().sanitized(), "valid bands are kept")
    }
}
