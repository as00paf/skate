package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TraversalLedgeTest {

    private val dt = 1f / 60f
    private val world = BoxWorld().apply { box("Floor", Vector3f(-10f, -1f, -10f), Vector3f(10f, 0f, 10f)) }
    /** 2 m high, x -1.5..1.5, its face at z = 3, its top 1 m deep. */
    private val wall = world.box("Wall", Vector3f(-1.5f, 0f, 3f), Vector3f(1.5f, 2f, 4f))
    private val step = TraversalStep(world)
    private val north = Vector3f(0f, 0f, 1f)
    private val tuning = LedgeTuning()
    /** Facing +Z, the right is -X. */
    private val right = Vector3f(-1f, 0f, 0f)

    private fun input(body: SlidingBody, jump: Boolean = false, move: Vector3f = Vector3f(), drop: Boolean = false) =
        TraversalInput(north, body.speed, grounded = !body.kinematic && body.position.y < 0.01f, jumpPressed = jump, move = move, dropPressed = drop)

    /** Stands 0.4 m from the wall at [x] and jumps. */
    private fun hang(c: TraversalComponent = TraversalComponent(), x: Float = 0f): SlidingBody {
        val b = SlidingBody(Vector3f(x, 0f, 2.6f), Vector3f())
        assertEquals(TraversalEvent.STARTED, step.update(c, b, input(b, jump = true), dt), "jump near the wall grabs (${c.lastLedgeRefusal}, ${c.lastReading})")
        repeat(120) { if (c.state == TraversalState.GRAB) step.update(c, b, input(b), dt) }
        assertEquals(TraversalState.HANG, c.state)
        return b
    }

    private fun play(c: TraversalComponent, b: SlidingBody, frames: Int, jump: Boolean = false, move: Vector3f = Vector3f(), drop: Boolean = false): List<TraversalEvent> {
        val events = ArrayList<TraversalEvent>()
        repeat(frames) {
            val e = step.update(c, b, input(b, jump, move, drop), dt)
            events += e
            if (e == TraversalEvent.FINISHED) return events
            b.integrate(dt)
        }
        return events
    }

    @Test
    fun `a jump near a ledge grabs it and hangs under the edge, kinematic`() {
        val c = TraversalComponent()
        val b = hang(c)
        assertTrue(b.kinematic, "attached to the edge, not falling")
        val feet = b.position
        assertEquals(0f, feet.x, 1e-4f)
        assertEquals(3f - tuning.wallGap, feet.z, 1e-4f, "just off the wall face")
        assertEquals(2f - (2f - tuning.minFootClearance), feet.y, 1e-4f, "as low as the ground allows under a 2 m edge")
        assertEquals(0f, b.yaw, 1e-4f, "facing the wall")
        val hold = c.hold.orFail()
        assertEquals(wall, hold.obstacle)
        listOf(hold.leftHand(tuning), hold.rightHand(tuning)).forEach {
            assertEquals(2f + tuning.palmUp, it.y, 1e-4f, "palms on the edge")
        }

        play(c, b, 120)
        assertEquals(TraversalState.HANG, c.state, "it keeps hanging with no input")
        assertEquals(feet, b.position, "without moving")
        assertEquals(0f, b.velocity.length(), 1e-4f)
    }

    @Test
    fun `no jump, ledges off, or a jump in the air does not grab`() {
        val b = SlidingBody(Vector3f(0f, 0f, 2.6f), Vector3f())
        val c = TraversalComponent()
        repeat(10) { assertEquals(TraversalEvent.NONE, step.update(c, b, input(b), dt)) }
        assertEquals(TraversalMove.LEDGE, c.lastReading.move, "the sensor sees the ledge")
        assertEquals(TraversalEvent.NONE, step.update(TraversalComponent(ledge = false), b, input(b, jump = true), dt))
        c.airGrab = false
        assertEquals(TraversalEvent.NONE, step.update(c, b, input(b, jump = true).copy(grounded = false), dt), "air grab off")
    }

    @Test
    fun `in the air a ledge at hand height ahead is caught without a press`() {
        val c = TraversalComponent()
        val b = SlidingBody(Vector3f(0f, 0.3f, 2.6f), Vector3f(0f, 0f, 1f))
        val events = (1..10).map { step.update(c, b, input(b), dt) }
        assertTrue(TraversalEvent.STARTED in events, "caught: ${c.lastReading}, ${c.lastLedgeRefusal}")
        repeat(120) { if (c.state == TraversalState.GRAB) step.update(c, b, input(b), dt) }
        assertEquals(TraversalState.HANG, c.state)
    }

    @Test
    fun `in the air an edge below the hands is not caught`() {
        listOf(1.2f).forEach { y ->
            val c = TraversalComponent()
            val b = SlidingBody(Vector3f(0f, y, 2.6f), Vector3f())
            repeat(10) { assertEquals(TraversalEvent.NONE, step.update(c, b, input(b).copy(grounded = false), dt), "feet at $y") }
        }
    }

    @Test
    fun `after a drop the edge is caught again in the air only after the regrab delay`() {
        val c = TraversalComponent(regrabDelay = 0.5f)
        val b = hang(c)
        assertEquals(TraversalEvent.FINISHED, play(c, b, 300, drop = true).last())
        b.place(Vector3f(0f, 0.3f, 2.6f), Vector3f())
        repeat(((0.5f - 0.05f) / dt).toInt()) { assertEquals(TraversalEvent.NONE, step.update(c, b, input(b), dt), "too soon after letting go") }
        val later = (1..20).map { step.update(c, b, input(b), dt) }
        assertTrue(TraversalEvent.STARTED in later, "caught once the delay is over")
    }

    @Test
    fun `a body teleported away while hanging lets go and is dynamic again`() {
        val c = TraversalComponent()
        val b = hang(c)
        b.position.set(0f, 0f, -5f)
        assertEquals(TraversalEvent.FINISHED, step.update(c, b, input(b), dt))
        assertFalse(c.active)
        assertFalse(b.kinematic)
        assertEquals(Vector3f(0f, 0f, -5f), b.position, "left where the teleport put it")
    }

    @Test
    fun `the grab jumps up to the hang along a path`() {
        val c = TraversalComponent()
        val b = SlidingBody(Vector3f(0f, 0f, 2.6f), Vector3f())
        step.update(c, b, input(b, jump = true), dt)
        assertEquals(TraversalState.GRAB, c.state)
        val heights = ArrayList<Float>()
        while (c.state == TraversalState.GRAB) {
            step.update(c, b, input(b), dt)
            heights += b.position.y
        }
        assertTrue(heights.size >= (tuning.grabDurationSec / dt).toInt() - 1, "takes the grab's duration: ${heights.size} frames")
        assertTrue(heights.zipWithNext().all { (a, n) -> n >= a - 1e-5f }, "rises without dipping")
    }

    @Test
    fun `an edge too short for both hands, or a hang into something, is refused`() {
        world.boxes.remove(world.boxes.first { it.go === wall })
        world.box("Narrow", Vector3f(-0.2f, 0f, 3f), Vector3f(0.2f, 2f, 4f))
        val c = TraversalComponent()
        val b = SlidingBody(Vector3f(0f, 0f, 2.6f), Vector3f())
        assertEquals(TraversalEvent.REFUSED, step.update(c, b, input(b, jump = true), dt))
        assertEquals(LedgeRefusal.EDGE_TOO_SHORT, c.lastLedgeRefusal)
        assertFalse(b.kinematic)

        world.boxes.removeLast()
        world.box("Wall", Vector3f(-1.5f, 0f, 3f), Vector3f(1.5f, 2f, 4f))
        world.box("Crate", Vector3f(0.1f, 0.8f, 2.7f), Vector3f(0.5f, 1.3f, 2.95f))
        assertEquals(TraversalEvent.REFUSED, step.update(c, b, input(b, jump = true), dt))
        assertEquals(LedgeRefusal.BLOCKED, c.lastLedgeRefusal)
    }

    @Test
    fun `shimmy moves along the edge and stops at the edge end`() {
        val c = TraversalComponent()
        val b = hang(c)
        val events = play(c, b, 30, move = right)
        assertEquals(TraversalState.SHIMMY, c.state)
        assertTrue(TraversalEvent.FINISHED !in events)
        assertEquals(-tuning.shimmySpeed * 30 * dt, b.position.x, 1e-3f, "at the shimmy speed, to the right (-X)")

        play(c, b, 600, move = right)
        val hold = c.hold.orFail()
        assertEquals(-1.5f + tuning.handSpread, hold.point().x, 1e-3f, "stops with the right hand at the edge's end")
        assertEquals(-1.5f, hold.rightHand(tuning).x, 0.051f)
        assertEquals(-1.5f + tuning.handSpread, b.position.x, 1e-3f, "the body stops too")
        assertEquals(0.1f, b.position.y, 1e-4f, "still hanging at the same height")
        assertEquals(TraversalState.SHIMMY, c.state, "holding the stick at the end keeps it there, hanging")

        play(c, b, 600, move = Vector3f(right).negate())
        assertEquals(1.5f - tuning.handSpread, b.position.x, 1e-3f, "and the other way, the left end")
        play(c, b, 1)
        assertEquals(TraversalState.HANG, c.state, "stick released: hangs")
    }

    @Test
    fun `shimmy stops where the top ends, not only where the wall ends`() {
        world.boxes.remove(world.boxes.first { it.go === wall })
        world.box("Wall left", Vector3f(-0.6f, 0f, 3f), Vector3f(1.5f, 2f, 4f))
        world.box("Wall right", Vector3f(-1.5f, 0f, 3f), Vector3f(-0.6f, 1.4f, 4f))
        val c = TraversalComponent()
        val b = hang(c)
        play(c, b, 600, move = right)
        assertEquals(-0.6f + tuning.handSpread, b.position.x, 0.051f)
    }

    @Test
    fun `a slight sideways stick below the threshold does not shimmy`() {
        val c = TraversalComponent()
        val b = hang(c)
        play(c, b, 60, move = Vector3f(right).mul(tuning.stickThreshold * 0.8f))
        assertEquals(0f, b.position.x, 1e-5f)
        assertEquals(TraversalState.HANG, c.state)
    }

    @Test
    fun `climb up stands on top`() {
        val back = Vector3f(north).negate()
        listOf<(TraversalComponent, SlidingBody) -> List<TraversalEvent>>(
            { c, b -> play(c, b, 1, jump = true) + play(c, b, 600) },
            { c, b -> play(c, b, 1, move = north) + play(c, b, 600) },
            { c, b -> play(c, b, 1, jump = true) + play(c, b, 600, move = back) },
        ).forEach { climb ->
            val c = TraversalComponent()
            val b = hang(c, x = 0.4f)
            val events = climb(c, b)
            assertEquals(TraversalEvent.FINISHED, events.last())
            assertEquals(TraversalState.NONE, c.state)
            assertFalse(b.kinematic, "dynamic again")
            assertEquals(2f, b.position.y, 1e-4f, "feet on the 2 m top")
            assertEquals(3f + tuning.climbInset, b.position.z, 1e-4f, "onto it, past the edge")
            assertEquals(0.4f, b.position.x, 1e-4f, "where it hung")
            assertEquals(0f, b.velocity.length(), 1e-4f, "standing still")
            assertNull(c.hold)
        }
    }

    @Test
    fun Climb_OutOfTheBracedHang_ShowsTheClimb() {
        val c = TraversalComponent()
        val b = hang(c)
        c.pose = TraversalComponent.HANG_BRACED
        play(c, b, 1, jump = true)
        assertEquals(TraversalState.CLIMB_UP.name, c.poseName)
    }

    @Test
    fun Climb_WithTheStickPushed_IsLeftOnceHeIsOnTheTop() {
        val c = TraversalComponent()
        val b = hang(c)
        val climbs = play(c, b, 600, move = north)
        assertEquals(TraversalEvent.FINISHED, climbs.last())
        assertTrue(climbs.size * dt < tuning.climbDurationSec - 0.05f, "after ${climbs.size} frames")
        assertEquals(2f, b.position.y, 1e-4f, "on the top")
        assertTrue(b.position.z >= 3.05f, "past the edge: ${b.position.z}")
        assertTrue(b.velocity.z > 0.5f, "moving on: ${b.velocity}")
    }

    @Test
    fun Grab_APressDuringIt_WorksInTheHang() {
        val used = listOf(true, false).map { jumps ->
            val c = TraversalComponent()
            val b = SlidingBody(Vector3f(0f, 0f, 2.6f), Vector3f())
            step.update(c, b, input(b, jump = true), dt)
            repeat(5) { step.update(c, b, input(b), dt) }
            step.update(c, b, input(b, jump = jumps, drop = !jumps), dt)
            repeat(30) { if (c.state == TraversalState.GRAB) step.update(c, b, input(b), dt) }
            c.state
        }
        assertEquals(listOf(TraversalState.CLIMB_UP, TraversalState.DROP), used)
    }

    @Test
    fun PressMemory_KeepsAPress_UntilItIsTooOld_AndNotTheOneThatLetGo() {
        val b = SlidingBody(Vector3f(), Vector3f())
        fun after(state: TraversalState, seconds: Float) = LocomotionComponent().also { walker ->
            val memory = PressMemory()
            memory.note(state, input(b, jump = true, drop = true), 0.3f, dt)
            repeat((seconds / dt).toInt()) { memory.note(state, input(b, drop = true), 0.3f, dt) }
            memory.handTo(walker)
        }
        val soon = after(TraversalState.VAULT, 0.25f)
        assertTrue(soon.jumpBuffer > 0f && soon.crouchBuffer > 0f)
        for (none in listOf(after(TraversalState.VAULT, 0.35f), after(TraversalState.BARS, 0f))) {
            assertEquals(0f to 0f, none.jumpBuffer to none.crouchBuffer)
        }
    }

    @Test
    fun `the climb rises up the wall before it moves onto the top`() {
        val c = TraversalComponent()
        val b = hang(c)
        play(c, b, 1, jump = true)
        assertEquals(TraversalState.CLIMB_UP, c.state)
        var lowestOverTop = Float.MAX_VALUE
        while (c.state == TraversalState.CLIMB_UP) {
            step.update(c, b, input(b), dt)
            if (b.position.z > 3.01f) lowestOverTop = minOf(lowestOverTop, b.position.y)
        }
        assertTrue(lowestOverTop >= 2f - 1e-4f, "never through the top: $lowestOverTop")
    }

    @Test
    fun `no room on the top refuses the climb and keeps hanging`() {
        val c = TraversalComponent()
        val b = hang(c)
        world.box("Low ceiling", Vector3f(-1.5f, 2.6f, 3.2f), Vector3f(1.5f, 3f, 4f))
        assertEquals(TraversalEvent.REFUSED, play(c, b, 1, jump = true).single())
        assertEquals(LedgeRefusal.NO_ROOM, c.lastLedgeRefusal)
        assertEquals(TraversalState.HANG, c.state)
        assertTrue(b.kinematic)
        play(c, b, 60, move = north)
        assertEquals(TraversalState.HANG, c.state, "pushing toward the wall does not climb either")
    }

    @Test
    fun `drop plays the drop clip until the hands leave, then falls dynamic, pushed off the wall`() {
        val clip = MoveClips.DROP
        val release = clip.window(MoveClips.LAND).orFail().start
        listOf(
            { c: TraversalComponent, b: SlidingBody -> step.update(c, b, input(b, drop = true), dt) },
            { c: TraversalComponent, b: SlidingBody -> step.update(c, b, input(b, move = Vector3f(north).negate()), dt) },
        ).forEach { letGo ->
            val c = TraversalComponent()
            val b = hang(c)
            val hung = Vector3f(b.position)
            assertEquals(TraversalEvent.MOVING, letGo(c, b))
            assertEquals(TraversalState.DROP, c.state, "the drop clip plays")
            assertTrue(b.kinematic, "still holding on")
            val events = play(c, b, 120)
            assertEquals(TraversalEvent.FINISHED, events.last())
            assertEquals(release / dt, events.size.toFloat(), 1.5f, "until the hands leave, at the start of its land window")
            assertEquals(TraversalState.NONE, c.state)
            assertFalse(b.kinematic, "dynamic: gravity takes it")
            b.position.fma(release - (events.size - 1) * dt, b.velocity)
            val off = clip.at(release)
            assertEquals(hung.y + off.y, b.position.y, 1e-3f, "lets go where the clip's hands leave")
            assertEquals(hung.z + off.z, b.position.z, 1e-3f)
            assertTrue(b.position.y > 0.01f, "in the air")
            assertTrue(b.velocity.z <= -tuning.dropPush + 1e-4f, "pushed off the wall: ${b.velocity}")
            assertNull(c.hold)
            assertEquals(TraversalEvent.NONE, step.update(c, b, input(b, jump = true), dt), "falling, a jump does not grab again")
        }
    }

    @Test
    fun `shimmying left plays the left shimmy`() {
        val c = TraversalComponent()
        val b = hang(c)
        play(c, b, 5, move = Vector3f(right).negate())
        assertEquals(TraversalState.SHIMMY, c.state)
        assertEquals(TraversalComponent.SHIMMY_LEFT, c.poseName)
        assertEquals("shimmy_left", c.animationOf(c.poseName))
        play(c, b, 5, move = right)
        assertEquals("SHIMMY", c.poseName, "right: the shimmy itself")
        play(c, b, 5)
        assertEquals("HANG", c.poseName)
    }

    @Test
    fun `hanging puts the hands on the edge, the feet on the wall and the hips against it`() {
        val c = TraversalComponent()
        hang(c)
        val goals = LedgePlanner.goals(c.hold.orFail(), c.state, 0f, tuning, world, -1, null).associateBy { it.name }
        assertEquals(TraversalGoals.ALL.toSet(), goals.keys)
        goals.values.forEach { assertEquals(1f, it.weight, "${it.name} at full weight") }
        val left = goals.getValue(TraversalGoals.LEFT_HAND).position
        val rightHand = goals.getValue(TraversalGoals.RIGHT_HAND).position
        assertTrue(left.x > rightHand.x, "left hand on the left (facing +Z, left is +X)")
        assertEquals(2f * tuning.handSpread, left.distance(rightHand), 1e-4f)
        listOf(TraversalGoals.LEFT_FOOT, TraversalGoals.RIGHT_FOOT).forEach {
            val foot = goals.getValue(it).position
            assertEquals(2.73f, foot.z, 1e-3f, "$it: the ankle off the wall, the ball of the foot on it")
            assertEquals(0.1f + tuning.wallFootHeight, foot.y, 1e-3f)
        }
        val hips = goals.getValue(TraversalGoals.HIPS).position
        assertEquals(2.75f, hips.z, 1e-3f, "hips against the wall")
        assertEquals(0.1f + tuning.hipHeight, hips.y, 1e-3f)
    }

    @Test
    fun `with no wall under the edge the feet and hips hang free, and the goals fade over the moves`() {
        val hold = LedgeHold(Vector3f(0f, 2f, 3f), Vector3f(0f, 0f, -1f), Vector3f(right), -1f, 1f, 1.9f, null)
        val air = BoxWorld()
        val goals = LedgePlanner.goals(hold, TraversalState.HANG, 0f, tuning, air, -1, null).associateBy { it.name }
        assertEquals(1f, goals.getValue(TraversalGoals.LEFT_HAND).weight)
        listOf(TraversalGoals.LEFT_FOOT, TraversalGoals.RIGHT_FOOT, TraversalGoals.HIPS).forEach { assertEquals(0f, goals.getValue(it).weight) }

        fun weight(state: TraversalState, time: Float, name: String) =
            LedgePlanner.goals(hold, state, time, tuning, world, -1, null).first { it.name == name }.weight
        assertEquals(0f, weight(TraversalState.GRAB, 0f, TraversalGoals.LEFT_HAND))
        assertEquals(1f, weight(TraversalState.GRAB, tuning.grabDurationSec, TraversalGoals.LEFT_HAND))
        assertEquals(1f, weight(TraversalState.CLIMB_UP, 0f, TraversalGoals.LEFT_HAND))
        assertEquals(0f, weight(TraversalState.CLIMB_UP, tuning.climbDurationSec, TraversalGoals.LEFT_HAND))
        assertEquals(0f, weight(TraversalState.CLIMB_UP, tuning.climbDurationSec * 0.7f, TraversalGoals.HIPS), "off the wall once over the top")
        assertTrue(LedgePlanner.goals(hold, TraversalState.VAULT, 0f, tuning, world, -1, null).isEmpty())
    }

    @Test
    fun `reset lets go of the ledge`() {
        val c = TraversalComponent()
        hang(c)
        c.reset()
        assertFalse(c.active)
        assertNull(c.hold)
        assertNull(c.path)
    }
}
