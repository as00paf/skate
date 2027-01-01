package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.TraversalComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import kotlin.math.abs

/** He faces +Z and hangs from a 2 m wall at z = 3, from x = -0.5 to 0.5. His right is -X. */
class HopTest {
    private val dt = 1f / 60f
    private val world = BoxWorld().apply { box("Floor", Vector3f(-10f, -1f, -10f), Vector3f(10f, 0f, 10f)) }
    private val step = TraversalStep(world)
    private val c = TraversalComponent()
    private val body = SlidingBody(Vector3f(0f, 0f, 2.6f), Vector3f())
    private val states = ArrayList<TraversalState>()

    private fun frame(jump: Boolean = false, move: Vector3f = Vector3f()) {
        val input = TraversalInput(Vector3f(0f, 0f, 1f).rotateY(body.yaw), 0f, !body.kinematic, jump, move)
        step.update(c, body, input, dt)
        states += c.state
    }

    private fun hang(depth: Float = 2f) {
        world.box("Ledge", Vector3f(-0.5f, 0f, 3f), Vector3f(0.5f, 2f, 3f + depth))
        frame(jump = true)
        repeat(30) { frame() }
        assertEquals(TraversalState.HANG, c.state)
        states.clear()
    }

    /** [side] 1 is on his right. */
    private fun beside(gap: Float, side: Float, top: Float = 2f, wide: Float = 1f) {
        val near = -side * (0.5f + gap)
        val far = near - side * wide
        world.box("Beside", Vector3f(minOf(near, far), 0f, 3f), Vector3f(maxOf(near, far), top, 5f))
    }

    private fun press(move: Vector3f = Vector3f()) {
        frame(jump = true, move = move)
        repeat(40) { frame() }
    }

    private fun stick(side: Float) = Vector3f(-side, 0f, 0f)

    @ParameterizedTest
    @CsvSource("1.4, 0.25", "1.8, 0.25", "1.8, 0.35")
    fun Jump_HopsToALedgeAbove(higher: Float, behind: Float) {
        world.box("Above", Vector3f(-2f, 2f, 3f + behind), Vector3f(2f, 2f + higher, 5f))
        hang(depth = behind)
        press()
        assertEquals(listOf(TraversalState.HOP, TraversalState.HANG), states.distinct())
        val hold = requireNotNull(c.hold)
        assertEquals(2f + higher, hold.edge.y, 0.01f)
        assertEquals(3f + behind - c.ledgeTuning.wallGap, body.position.z, 0.01f)
        assertEquals(hold.feet(c.ledgeTuning).y, body.position.y, 0.01f)
        assertTrue(body.position.y >= 2f + c.ledgeTuning.minFootClearance - 0.01f, "over his old ledge")
    }

    @Test
    fun Jump_ClimbsUp_WithNoLedgeInReachAbove() {
        world.box("Too high", Vector3f(-2f, 3.9f, 3.2f), Vector3f(2f, 4f, 5f))
        hang()
        press()
        assertEquals(TraversalState.CLIMB_UP, states.first())
        assertFalse(TraversalState.HOP in states)
    }

    @Test
    fun Jump_ClimbsUp_WhereThereIsRoomToStandBeforeTheNextWall() {
        world.box("Farther back", Vector3f(-2f, 0f, 3.8f), Vector3f(2f, 3.5f, 5f))
        hang()
        press()
        assertEquals(TraversalState.CLIMB_UP, states.first())
    }

    @Test
    fun Jump_DoesNotHopThroughARoof() {
        world.box("Above", Vector3f(-2f, 2f, 3.25f), Vector3f(2f, 3.5f, 5f))
        world.box("Roof", Vector3f(-2f, 2.4f, 2f), Vector3f(2f, 2.5f, 3.25f))
        hang(depth = 0.25f)
        press()
        assertFalse(TraversalState.HOP in states)
    }

    @ParameterizedTest
    @CsvSource("0.5, 0, 1", "0.5, 0, -1", "1.5, 0, 1", "1.5, 0, -1", "0, 0.1, 1", "0.5, 0.3, -1", "0.5, -0.3, 1")
    fun Jump_WithTheStickSideways_HopsToTheLedgeBeside(gap: Float, higher: Float, side: Float) {
        beside(gap, side, top = 2f + higher)
        hang()
        repeat(20) { frame(move = stick(side)) }
        states.clear()
        press(stick(side))
        assertEquals(listOf(TraversalState.HOP, TraversalState.HANG), states.distinct())
        assertEquals(-side * (0.5f + gap + c.ledgeTuning.handSpread), body.position.x, 0.06f)
        assertEquals(2f + higher, requireNotNull(c.hold).edge.y, 0.01f)
    }

    @ParameterizedTest
    @ValueSource(strings = ["too far", "too high", "too narrow", "a wall between", "nothing"])
    fun Jump_WithTheStickSideways_StaysWithNoLedgeThere(what: String) {
        when (what) {
            "too far" -> beside(1.7f, 1f)
            "too high" -> beside(0.5f, 1f, top = 2.5f)
            "too narrow" -> beside(0.5f, 1f, wide = 0.3f)
            "a wall between" -> {
                beside(0.5f, 1f)
                world.box("Between", Vector3f(-0.8f, 0f, 2f), Vector3f(-0.7f, 4f, 3f))
            }
        }
        hang()
        press(stick(1f))
        assertFalse(TraversalState.HOP in states)
        assertEquals(TraversalState.HANG, c.state)
        frame(jump = true, move = stick(1f))
        assertEquals(TraversalState.HOP, c.refusal?.move)
    }

    @Test
    fun AJumpPressedDuringAHop_HopsOnAtOnce() {
        world.box("Above", Vector3f(-2f, 2f, 3.25f), Vector3f(2f, 3.4f, 5f))
        world.box("Highest", Vector3f(-2f, 3.4f, 3.5f), Vector3f(2f, 4.8f, 5f))
        hang(depth = 0.25f)
        frame(jump = true)
        repeat(20) { frame() }
        frame(jump = true)
        repeat(60) { frame() }
        assertEquals(listOf(TraversalState.HOP, TraversalState.HANG), states.distinct())
        assertTrue(states.count { it == TraversalState.HOP } > 55, "no stop between them: $states")
        assertEquals(4.8f, requireNotNull(c.hold).edge.y, 0.01f)
    }

    @Test
    fun TheHands_GoFromOneEdgeToTheOther() {
        beside(1.5f, 1f)
        hang()
        val old = requireNotNull(c.hold)
        repeat(20) { frame(move = stick(1f)) }
        frame(jump = true, move = stick(1f))
        val hop = requireNotNull(c.hopping)
        val next = requireNotNull(c.hold)
        fun hand(time: Float) = hop.goals(next, time, c.ledgeTuning).first()
        assertEquals(0f, hand(0f).position.distance(old.leftHand(c.ledgeTuning)), 0.01f)
        assertEquals(0f, hand(0.5f).position.distance(next.leftHand(c.ledgeTuning)), 0.01f)
        val between = (0..50).map { hand(it / 100f) }
        between.zipWithNext().filter { (a, b) -> a.position.distance(b.position) > 0.1f }
            .forEach { (a, b) -> assertTrue(abs(a.weight) + abs(b.weight) < 0.01f, "he lets go first") }
    }
}
