package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.physics3d.IkProbes
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

/** GPL-55 (ANI-33 slice i5): the vault, over a fake world of boxes. */
class TraversalVaultTest {

    private val dt = 1f / 60f
    private val world = BoxWorld().apply { box("Floor", Vector3f(-10f, -1f, -10f), Vector3f(10f, 0f, 10f)) }
    /** A box across the path: near face at z = 3, 1 m high, 0.4 m deep. */
    private val box = world.box("Box", Vector3f(-2f, 0f, 3f), Vector3f(2f, 1f, 3.4f))
    private val step = TraversalStep(world)
    private val north = Vector3f(0f, 0f, 1f)

    private class Run(val body: SlidingBody) {
        val events = ArrayList<TraversalEvent>()
        var startedAt = Float.NaN
        var maxY = 0f
        /** Lowest feet height seen while the feet were over the box's top (z between its faces). */
        var lowestOverTop = Float.MAX_VALUE
        var midMoveKinematic = false
        val started: Boolean get() = TraversalEvent.STARTED in events
    }

    /** Runs toward +Z at [speed] from z = 0 until the move ends, or until just short of the box when nothing started. */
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

    // --- Acceptance (GPL-55) ------------------------------------------------------------------------------------------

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
        assertTrue(running.startedAt in 1.96f..2.44f, "inside the vault's contact band: ${running.startedAt}")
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
        // A post beside the landing spot: the sensor's centre-line probes miss it, the body would land against it.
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

    // --- The rest of the slice ------------------------------------------------------------------------------------------

    @Test
    fun `a faster run plays the vault faster, within the rates`() {
        val t = VaultTuning()
        assertEquals(1f, t.rate(t.authoredSpeed), 1e-6f)
        assertEquals(t.maxRate, t.rate(100f))
        assertEquals(t.minRate, t.rate(0f))
        val walk = run(speed = 2f) { z -> z in 2.1f..2.3f }.events.count { it == TraversalEvent.MOVING }
        val sprint = run(speed = 7.5f).events.count { it == TraversalEvent.MOVING }
        assertTrue(sprint < walk, "sprint $sprint frames, walk $walk frames")
    }

    @Test
    fun `the hands plant on the top at the plant and let go around it`() {
        val reading = TraversalSensor(IkProbes(world)).classify(Vector3f(0f, 0f, 2.2f), north)
        assertEquals(TraversalMove.VAULT, reading.move)
        val plan = VaultPlanner.plan(Vector3f(0f, 0f, 2.2f), 3f, reading, VaultTuning(), TraversalBands(), world, -1).plan!!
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
    fun `a warp past the stretch limit is refused`() {
        val reading = TraversalSensor(IkProbes(world)).classify(Vector3f(0f, 0f, 2.2f), north)
        val stiff = VaultTuning(maxStretch = 0f)
        val result = VaultPlanner.plan(Vector3f(0f, 0f, 2.2f), 3f, reading.copy(landing = Vector3f(0f, 0f, 4.5f)), stiff, TraversalBands(), world, -1)
        assertNull(result.plan)
        assertEquals(VaultRefusal.WARP, result.refusal)
        assertEquals(VaultRefusal.NO_LANDING, VaultPlanner.plan(Vector3f(), 3f, reading.copy(landing = null), VaultTuning(), TraversalBands(), world, -1).refusal)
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

    @Test
    fun `the component is in Add Component, with EN and FR labels for every setting`() {
        assertTrue(ComponentType.TRAVERSAL.instantiate() is TraversalComponent)
        assertEquals(ComponentType.TRAVERSAL, TraversalComponent().type)
        fun table(name: String) = Properties().also { p -> File("src/main/resources/editor/strings/$name").reader(Charsets.UTF_8).use(p::load) }
        val en = table("ecs.properties").apply { putAll(table("components.properties")) }
        val fr = table("ecs_fr.properties").apply { putAll(table("components_fr.properties")) }
        fun fields(type: Class<*>, prefix: String) = type.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }
            .map { "$prefix.${it.name}" }
        val keys = listOf("component.TraversalComponent") +
            listOf("vault", "autoVault", "autoVaultSpeed", "bands", "vaultTuning", "animations", "runtime", "state", "ahead", "lastRefusal")
                .map { "component.TraversalComponent.$it" } +
            fields(TraversalBands::class.java, "component.TraversalBands") + fields(VaultTuning::class.java, "component.VaultTuning")
        val all = keys + keys.drop(1).map { "$it.tooltip" }
        assertEquals(emptyList<String>(), all.filterNot { en.containsKey(it) })
        assertEquals(emptyList<String>(), all.filterNot { fr.containsKey(it) })
    }
}
