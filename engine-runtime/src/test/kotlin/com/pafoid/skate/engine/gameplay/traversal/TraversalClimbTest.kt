package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.ClimbableComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Without a clip source the moves follow the built-in paths ([MoveClips]); with one, the clip's own. */
class TraversalClimbTest {

    private val dt = 1f / 60f
    private val world = BoxWorld().apply { box("Floor", Vector3f(-10f, -1f, -10f), Vector3f(10f, 0f, 10f)) }
    private val step = TraversalStep(world)
    private val north = Vector3f(0f, 0f, 1f)
    private val south = Vector3f(0f, 0f, -1f)

    private fun input(b: SlidingBody, speed: Float = b.speed, jump: Boolean = false, move: Vector3f = Vector3f(), drop: Boolean = false) =
        TraversalInput(north, speed, grounded = !b.kinematic && b.position.y < 0.01f, jumpPressed = jump, move = move, dropPressed = drop)

    private fun play(c: TraversalComponent, b: SlidingBody, frames: Int, move: Vector3f = Vector3f(), drop: Boolean = false, speed: Float = 0f): List<TraversalEvent> {
        val events = ArrayList<TraversalEvent>()
        repeat(frames) {
            val e = step.update(c, b, input(b, speed = speed, move = move, drop = drop), dt)
            events += e
            if (e == TraversalEvent.FINISHED) return events
            b.integrate(dt)
        }
        return events
    }

    /** 2 m wide, 1 m deep, its face at z = 1. */
    private fun stepBox(height: Float = 0.35f) = world.box("Step", Vector3f(-1f, 0f, 1f), Vector3f(1f, height, 2f))

    @Test
    fun `walking into a knee-high step steps up onto it and walks on`() {
        stepBox()
        val c = TraversalComponent()
        val b = SlidingBody(Vector3f(0f, 0f, 0.6f), Vector3f(0f, 0f, 1.5f))
        assertEquals(TraversalEvent.STARTED, step.update(c, b, input(b, move = north), dt), "${c.lastReading} ${c.lastClimbRefusal}")
        assertEquals(TraversalState.STEP_UP, c.state)
        assertTrue(b.kinematic)
        assertEquals("step_up", c.animationOf(c.poseName), "plays the step-up clip")
        val events = play(c, b, 200)
        assertEquals(TraversalEvent.FINISHED, events.last())
        assertEquals(MoveClips.STEP_UP.duration / dt, events.size.toFloat(), 1.5f, "takes the clip's length")
        assertEquals(0.35f, b.position.y, 1e-4f, "on the tread")
        assertTrue(b.position.z in 1.25f..1.6f, "past the face, on the step: ${b.position}")
        assertFalse(b.kinematic)
        assertEquals(1.5f, b.speed, 1e-3f, "walks on at its pace")
        assertEquals(TraversalState.NONE, c.state)
    }

    @Test
    fun `the step-up's top window ends on the tread, and the feet stay at its height after`() {
        stepBox()
        val c = TraversalComponent()
        val b = SlidingBody(Vector3f(0f, 0f, 0.6f), Vector3f(0f, 0f, 1.5f))
        step.update(c, b, input(b, move = north), dt)
        val move = c.move.orFail()
        val top = MoveClips.STEP_UP.window(MoveClips.TOP).orFail()
        assertTrue(move.at(top.end).distance(Vector3f(0f, 0.35f, 1f + c.climbTuning.stepInset)) < 0.03f, "the window ends on the target: ${move.at(top.end)}")
        move.path.filter { it.time > top.end }.forEach { assertEquals(0.35f, it.position.y, 0.01f) }
        assertEquals(0f, move.at(0f).y, 1e-5f, "starts at the feet")
    }

    @Test
    fun `no step-up when running, on a low step, on stairs, or with it off`() {
        stepBox()
        fun at(c: TraversalComponent = TraversalComponent(), speed: Float = 1.5f): TraversalEvent {
            val b = SlidingBody(Vector3f(0f, 0f, 0.6f), Vector3f(0f, 0f, speed))
            return step.update(c, b, input(b, move = north), dt)
        }
        assertEquals(TraversalEvent.NONE, at(speed = 5f), "running: the controller takes the step")
        assertEquals(TraversalEvent.NONE, at(TraversalComponent(stepUp = false)))
        val b = SlidingBody(Vector3f(0f, 0f, 0.6f), Vector3f())
        assertEquals(TraversalEvent.NONE, step.update(TraversalComponent(), b, input(b), dt), "standing still: not walking into it")

        world.boxes.removeLast()
        stepBox(0.2f)
        assertEquals(TraversalEvent.NONE, at(), "lower than Step Up Min Height: walked over")

        world.boxes.removeLast()
        world.box("Stair 1", Vector3f(-1f, 0f, 1f), Vector3f(1f, 0.15f, 3f))
        world.box("Stair 2", Vector3f(-1f, 0.15f, 1.3f), Vector3f(1f, 0.3f, 3f))
        val c = TraversalComponent()
        val s = SlidingBody(Vector3f(0f, 0f, 0.85f), Vector3f(0f, 0f, 1.5f))
        assertEquals(TraversalEvent.NONE, step.update(c, s, input(s, move = north), dt), "stairs: ${c.lastReading}")
        assertEquals(TraversalMove.STEP, c.lastReading.move)
    }

    @Test
    fun `a step-up follows the Animator's clip when there is one`() {
        stepBox()
        val c = TraversalComponent()
        val asked = ArrayList<String>()
        val slow = MoveClips.keyed("parkour_step_up", 2f, listOf(0f to Vector3f(), 0.35f to Vector3f(0f, 0f, 0.25f), 1f to Vector3f(0f, 0.6f, 1f)))
        c.clipSource = MoveClipSource { name, _ -> asked += name; if (name == "step_up") slow else null }
        val b = SlidingBody(Vector3f(0f, 0f, 0.6f), Vector3f(0f, 0f, 1.5f))
        assertEquals(TraversalEvent.STARTED, step.update(c, b, input(b, move = north), dt))
        assertEquals(listOf("step_up"), asked)
        val events = play(c, b, 300)
        assertEquals(2f / dt, events.size.toFloat(), 1.5f, "the clip's 2 s")
        assertEquals(0.35f, b.position.y, 1e-4f, "its missing top window comes from the built-in one: still onto the tread")
    }

    /** Its face at z = 3, its top 1 m deep. */
    private fun ledgeWall() = world.box("Wall", Vector3f(-1.5f, 0f, 3f), Vector3f(1.5f, 2f, 4f))

    @Test
    fun `a jump at a ledge while running runs up the wall onto its top`() {
        ledgeWall()
        val c = TraversalComponent()
        val b = SlidingBody(Vector3f(0f, 0f, 0.5f), Vector3f(0f, 0f, 6f))
        assertEquals(TraversalEvent.STARTED, step.update(c, b, input(b, jump = true), dt), "refusal: ${c.lastClimbRefusal}")
        assertEquals(TraversalState.WALL_RUN, c.state)
        assertEquals("wall_run_climb", c.animationOf(c.poseName))
        val hold = c.hold.orFail()
        val hand = hold.leftHand(c.ledgeTuning)
        assertEquals(2f + c.ledgeTuning.palmUp, hand.y, 1e-4f, "the hands' goals are on the edge")
        val clip = MoveClips.WALL_RUN
        val ledge = clip.window(MoveClips.LEDGE).orFail()
        val atLedge = c.move.orFail().at(ledge.end)
        assertTrue(atLedge.z < 3f && atLedge.y > 0.5f, "the hands catch the edge from in front of the wall: $atLedge")
        val events = play(c, b, 300)
        assertEquals(TraversalEvent.FINISHED, events.last())
        assertEquals(clip.duration / dt, events.size.toFloat(), 1.5f)
        assertEquals(2f, b.position.y, 1e-4f, "stands on the top")
        assertTrue(b.position.z in 3.3f..3.5f, "past the edge: ${b.position}")
        assertFalse(b.kinematic)
    }

    @Test
    fun `walking up, or too near to fit the clip, a jump grabs the ledge instead`() {
        ledgeWall()
        listOf(
            TraversalComponent() to 2f,
            TraversalComponent(wallRun = false) to 6f,
            TraversalComponent() to 6f,
        ).forEach { (c, speed) ->
            val b = SlidingBody(Vector3f(0f, 0f, 2.6f), Vector3f(0f, 0f, speed))
            assertEquals(TraversalEvent.STARTED, step.update(c, b, input(b, jump = true), dt))
            assertEquals(TraversalState.GRAB, c.state, "speed $speed, wall run ${c.wallRun}")
        }
    }

    @Test
    fun `no wall run without room on the top`() {
        ledgeWall()
        world.box("Crate", Vector3f(-1f, 2f, 3.1f), Vector3f(1f, 3f, 3.8f))
        val plan = ClimbPlanner.wallRun(
            Vector3f(0f, 0f, 0.5f), Vector3f(0f, 2f, 3f), Vector3f(0f, 0f, -1f), null, MoveClips.WALL_RUN, ClimbTuning(), LedgeTuning(), world, -1, null,
        )
        assertNull(plan.move)
        assertEquals(ClimbRefusal.NO_ROOM, plan.refusal)
    }

    /** Its face at z = 1, its top 1 m deep. */
    private fun climbWall(kind: ClimbKind? = ClimbKind.WALL) = world.box("Climbing wall", Vector3f(-1.5f, 0f, 1f), Vector3f(1.5f, 4f, 2f))
        .also { go -> kind?.let { go.addComponent(ClimbableComponent(it)) } }

    private fun startClimb(c: TraversalComponent, jump: Boolean = true, move: Vector3f = Vector3f()): SlidingBody {
        val b = SlidingBody(Vector3f(0f, 0f, 0.5f), Vector3f())
        assertEquals(TraversalEvent.STARTED, step.update(c, b, input(b, jump = jump, move = move), dt))
        return b
    }

    @Test
    fun `a jump at a climbable wall climbs it at the clip's pace, and holds still without input`() {
        climbWall()
        val c = TraversalComponent()
        val b = startClimb(c)
        assertEquals(TraversalState.WALL_CLIMB, c.state)
        assertTrue(b.kinematic)
        assertEquals(0f, b.yaw, 1e-4f, "facing the wall")
        play(c, b, 60, move = north)
        assertEquals(1f - c.climbTuning.wallGap, b.position.z, 1e-4f, "off the wall face")
        assertEquals(MoveClips.WALL_UP.at(1f).y, b.position.y, 0.02f, "a second of the up clip")
        assertEquals("wall_up", c.animationOf(c.poseName))
        val y = b.position.y
        play(c, b, 30)
        assertEquals(y, b.position.y, 1e-5f, "holds on")
        assertEquals(0f, b.velocity.length(), 1e-5f)
        assertEquals(TraversalState.WALL_CLIMB, c.state)
    }

    @Test
    fun `climbing down plays the down clip and ends standing on the ground`() {
        climbWall()
        val c = TraversalComponent()
        val b = startClimb(c)
        play(c, b, 60, move = north)
        val events = play(c, b, 400, move = south)
        assertEquals(TraversalEvent.FINISHED, events.last())
        assertTrue(events.size in 50..70, "the down clip's pace: ${events.size} frames for ${MoveClips.WALL_UP.at(1f).y} m")
        assertEquals(0f, b.position.y, 1e-4f, "on the ground")
        assertFalse(b.kinematic)
        assertEquals(TraversalState.NONE, c.state)

        val again = TraversalComponent()
        val d = startClimb(again)
        play(again, d, 60, move = north)
        play(again, d, 1, move = south)
        assertEquals(TraversalComponent.WALL_CLIMB_DOWN, again.poseName)
        assertEquals("wall_down", again.animationOf(again.poseName))
    }

    @Test
    fun `at the top of the wall it climbs up onto it`() {
        climbWall()
        val c = TraversalComponent()
        val b = startClimb(c)
        var climbedUp = false
        val events = ArrayList<TraversalEvent>()
        repeat(800) {
            if (events.lastOrNull() == TraversalEvent.FINISHED) return@repeat
            events += step.update(c, b, input(b, move = north), dt)
            climbedUp = climbedUp || c.state == TraversalState.CLIMB_UP
        }
        assertTrue(climbedUp, "climbs up from the top of the wall")
        assertEquals(TraversalEvent.FINISHED, events.last())
        assertEquals(4f, b.position.y, 1e-4f, "stands on the top")
        assertTrue(b.position.z in 1.05f..1f + c.ledgeTuning.climbInset, "past the edge: ${b.position.z}")
    }

    @Test
    fun `crouch lets go of the wall, and a wall that is not climbable is not climbed`() {
        climbWall()
        val c = TraversalComponent()
        val b = startClimb(c)
        play(c, b, 60, move = north)
        val events = play(c, b, 1, drop = true)
        assertEquals(TraversalEvent.FINISHED, events.last())
        assertFalse(b.kinematic)
        assertEquals(-c.ledgeTuning.dropPush, b.velocity.z, 1e-4f, "pushed off")
        assertTrue(b.position.y > 0.5f, "from where it was")

        world.boxes.removeLast()
        climbWall(kind = null)
        val plain = SlidingBody(Vector3f(0f, 0f, 0.4f), Vector3f())
        assertEquals(TraversalEvent.NONE, step.update(TraversalComponent(), plain, input(plain, jump = true), dt))
        world.boxes.removeLast()
        climbWall()
        assertEquals(TraversalEvent.NONE, step.update(TraversalComponent(climb = false), plain, input(plain, jump = true), dt))
        assertEquals(TraversalEvent.NONE, step.update(TraversalComponent(), plain, input(plain, move = north), dt), "a wall needs the jump")
    }

    @Test
    fun `the hands and feet go on the wall while climbing`() {
        climbWall()
        val c = TraversalComponent()
        val b = startClimb(c)
        play(c, b, 60, move = north)
        val goals = ClimbPlanner.goals(c.climbHold.orFail(), c.climbTuning, world, -1, null).associateBy { it.name }
        assertEquals(setOf(TraversalGoals.LEFT_HAND, TraversalGoals.RIGHT_HAND, TraversalGoals.LEFT_FOOT, TraversalGoals.RIGHT_FOOT), goals.keys)
        goals.values.forEach {
            assertEquals(1f, it.weight)
            assertEquals(0.95f, it.position.z, 1e-3f, "${it.name} on the face")
        }
        assertEquals(b.position.y + c.climbTuning.handHeight, goals.getValue(TraversalGoals.LEFT_HAND).position.y, 1e-4f)
        assertTrue(goals.getValue(TraversalGoals.LEFT_HAND).position.x > goals.getValue(TraversalGoals.RIGHT_HAND).position.x)
    }

    /** 0.6 m wide, 2.5 m high, up a platform whose face is at z = 1.1. */
    private fun ladder() {
        world.box("Platform", Vector3f(-1f, 0f, 1.1f), Vector3f(1f, 2.5f, 2.1f))
        world.box("Ladder", Vector3f(-0.3f, 0f, 1f), Vector3f(0.3f, 2.5f, 1.1f)).addComponent(ClimbableComponent(ClimbKind.LADDER))
    }

    @Test
    fun `walking into a ladder climbs it, up and down at the ladder clip's pace`() {
        ladder()
        val c = TraversalComponent()
        val b = startClimb(c, jump = false, move = north)
        assertEquals(TraversalState.LADDER, c.state)
        assertEquals("ladder", c.animationOf(c.poseName))
        val cycle = MoveClips.LADDER
        play(c, b, (cycle.duration / dt).toInt(), move = north)
        assertEquals(cycle.travel.y, b.position.y, 0.02f, "one cycle up")
        play(c, b, (cycle.duration / dt / 2).toInt(), move = south)
        assertEquals(cycle.travel.y / 2f, b.position.y, 0.02f, "half a cycle back down")
        assertEquals("LADDER", c.poseName, "down a ladder plays the ladder clip")
        val events = play(c, b, 200, move = south)
        assertEquals(TraversalEvent.FINISHED, events.last())
        assertEquals(0f, b.position.y, 1e-4f)
    }

    @Test
    fun `a ladder walked into at its very edge is climbed in front of its middle`() {
        ladder()
        for (side in listOf(-0.29f, 0.29f)) {
            val c = TraversalComponent()
            val b = SlidingBody(Vector3f(side, 0f, 0.5f), Vector3f())
            assertEquals(TraversalEvent.STARTED, step.update(c, b, input(b, move = north), dt))
            val events = play(c, b, 600, move = north)
            assertEquals(0f, b.position.x, 0.06f, "from $side")
            assertEquals(TraversalEvent.FINISHED, events.last(), "from $side: state ${c.state}")
            assertEquals(2.5f, b.position.y, 1e-4f, "from $side")
        }
    }

    @Test
    fun `a climb found past the edge of its face, seen slanted, goes onto the face`() {
        climbWall()
        val tuning = TraversalComponent().climbTuning
        val slanted = Vector3f(-0.14f, 0f, -1f).normalize()
        fun from(x: Float): ClimbHold {
            val found = ClimbHold(ClimbKind.WALL, slanted, Vector3f(x, 0f, 0.7f), null)
            return ontoFace(found, tuning, Probe(world))
        }
        val moved = from(-1.53f)
        assertEquals(-1.5f + tuning.handSpread, moved.feet.x, 0.07f)
        assertEquals(1f - tuning.wallGap, moved.feet.z, 1e-3f)
        assertTrue(moved.normal.distance(south) < 1e-4f, "square to the wall: ${moved.normal}")
        assertEquals(0.4f, from(0.4f).feet.x, 1e-6f, "in the middle of a wall it stays")
    }

    @Test
    fun `at the top of the ladder it climbs onto the platform`() {
        ladder()
        val c = TraversalComponent()
        val b = startClimb(c, jump = false, move = north)
        val events = play(c, b, 600, move = north)
        assertEquals(TraversalEvent.FINISHED, events.last(), "state ${c.state}, ${c.lastLedgeRefusal}")
        assertEquals(2.5f, b.position.y, 1e-4f)
        assertTrue(b.position.z > 1.1f, "on the platform: ${b.position}")
    }

    @Test
    fun `every move state and variant asks for a clip`() {
        val c = TraversalComponent()
        val onlyVariants = setOf(TraversalState.NONE, TraversalState.HOP)
        TraversalState.entries.filter { it !in onlyVariants && it.name !in TraversalComponent.UNCLIPPED }
            .forEach { assertTrue(c.animationOf(it.name) != null, "$it") }
        HopWay.entries.forEach { assertTrue(c.animationOf(it.pose) != null, "$it") }
        TraversalComponent.UNCLIPPED.forEach { assertNull(c.animationOf(it), "$it waits for its clip") }
        listOf(TraversalComponent.SHIMMY_LEFT, TraversalComponent.WALL_CLIMB_DOWN).forEach { assertTrue(c.animationOf(it) != null, it) }
        val old = TraversalComponent(animations = mapOf("VAULT" to "my_vault"))
        assertEquals("my_vault", old.animationOf("VAULT"))
        assertEquals("ladder", old.animationOf("LADDER"))
    }
}
