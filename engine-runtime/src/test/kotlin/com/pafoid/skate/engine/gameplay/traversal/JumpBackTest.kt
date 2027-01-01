package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.ClimbableComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.STANDARD_GRAVITY
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.PI
import kotlin.math.abs

/** He faces +Z at a face at z = 3; what is behind him is at a lower z. */
class JumpBackTest {
    private val dt = 1f / 60f
    private val world = BoxWorld().apply { box("Floor", Vector3f(-10f, -1f, -10f), Vector3f(10f, 0f, 10f)) }
    private val step = TraversalStep(world)
    private val c = TraversalComponent()
    private val body = SlidingBody(Vector3f(0f, 0f, 2.6f), Vector3f())
    private val states = ArrayList<TraversalState>()

    enum class From(val kind: ClimbKind?, val stick: Vector3f) {
        LEDGE(null, Vector3f(0f, 0f, -1f)),
        WALL(ClimbKind.WALL, Vector3f(0f, 0f, 1f)),
        LADDER(ClimbKind.LADDER, Vector3f(0f, 0f, 1f)),
    }

    private val floor: Float get() = world.boxes.filter {
        body.position.z in it.min.z..it.max.z && it.max.y <= body.position.y + 0.05f
    }.maxOfOrNull { it.max.y } ?: -100f

    private fun frame(jump: Boolean = false, move: Vector3f = Vector3f(), drop: Boolean = false): TraversalEvent {
        val grounded = !body.kinematic && body.position.y <= floor + 0.01f
        val facing = Vector3f(0f, 0f, 1f).rotateY(body.yaw)
        val input = TraversalInput(facing, body.speed, grounded, jump, move, drop)
        val event = step.update(c, body, input, dt)
        states += c.state
        if (!body.kinematic) {
            body.velocity.y -= STANDARD_GRAVITY * dt
            body.position.fma(dt, body.velocity)
            if (body.position.y <= floor) {
                body.position.y = floor
                body.velocity.zero()
            }
        }
        return event
    }

    private fun caught(from: From) {
        val face = world.box("Face", Vector3f(-2f, 0f, 3f), Vector3f(2f, if (from == From.LEDGE) 2.1f else 6f, 4f))
        from.kind?.let { face.addComponent(ClimbableComponent(it)) }
        frame(jump = true)
    }

    private fun hold(from: From) {
        caught(from)
        repeat(60) { frame(move = if (from == From.LEDGE) Vector3f() else from.stick) }
        val held = setOf(TraversalState.HANG, TraversalState.WALL_CLIMB, TraversalState.LADDER)
        assertTrue(c.state in held, "$from: ${c.state}")
    }

    private fun leap(from: From, until: () -> Boolean) {
        frame(jump = true, move = from.stick)
        assertEquals(TraversalState.JUMP_BACK, c.state, "${c.refusal?.reason}")
        repeat(120) { if (!until()) frame(move = from.stick) }
        assertTrue(until(), "$from ends at ${body.position}, $states")
    }

    @ParameterizedTest
    @EnumSource(From::class)
    fun JumpBack_CatchesALedgeTwoMetresBehind(from: From) {
        hold(from)
        world.box("Behind", Vector3f(-2f, 0f, -2f), Vector3f(2f, body.position.y + 2.2f, 1f))
        leap(from) { c.state == TraversalState.HANG || c.state == TraversalState.CLIMB_UP }
        assertEquals(1f + c.ledgeTuning.wallGap, body.position.z, 0.05f)
        assertEquals(PI.toFloat(), abs(body.yaw), 0.05f, "he faces the ledge behind")
    }

    @ParameterizedTest
    @EnumSource(From::class)
    fun JumpBack_LandsOnADeckThreeMetresBehind(from: From) {
        hold(from)
        val deck = body.position.y
        world.box("Deck", Vector3f(-2f, -0.5f, -5f), Vector3f(2f, deck, 0f))
        leap(from) { !c.active && body.position.z < 0f && body.position.y <= floor }
        assertEquals(deck, body.position.y, 1e-3f, "stands on the deck: ${body.position}")
        assertEquals(PI.toFloat(), abs(body.yaw), 0.05f)
    }

    @ParameterizedTest
    @EnumSource(From::class, names = ["WALL", "LADDER"])
    fun JumpPressed_JustAfterTheCatch_IsDropped_AndLaterThrowsHimBack(from: From) {
        caught(from)
        repeat(5) { frame(move = from.stick) }
        frame(jump = true, move = from.stick)
        repeat(17) { frame(move = from.stick) }
        assertFalse(TraversalState.JUMP_BACK in states, "pressed 0.1 s after the catch")
        frame(jump = true, move = from.stick)
        assertEquals(TraversalState.JUMP_BACK, c.state, "pressed 0.4 s after the catch")
    }

    @Test
    fun StickHeldAtTheWall_DoesNothingUntilItMoves() {
        hold(From.WALL)
        world.box("Behind", Vector3f(-2f, 0f, -2f), Vector3f(2f, body.position.y + 2.2f, 1f))
        leap(From.WALL) { c.state == TraversalState.HANG }
        repeat(30) { frame(move = From.WALL.stick) }
        assertEquals(TraversalState.HANG, c.state, "the same stick now points away from what he holds")
        frame()
        frame(move = From.WALL.stick)
        assertEquals(TraversalState.DROP, c.state, "pushed again, it lets go")
    }

    @Test
    fun Drop_TurnsIntoAJumpBack_WhileTheHandsHold() {
        hold(From.LEDGE)
        repeat(20) { frame(move = From.LEDGE.stick) }
        assertEquals(TraversalState.DROP, c.state)
        frame(jump = true)
        assertEquals(TraversalState.JUMP_BACK, c.state)
    }

    @Test
    fun StickAwayAlone_StillDrops() {
        hold(From.LEDGE)
        repeat(60) { frame(move = From.LEDGE.stick) }
        assertFalse(TraversalState.JUMP_BACK in states)
        assertEquals(TraversalState.NONE, c.state)
        assertEquals(1, states.zipWithNext().count { (a, b) -> a != b && b == TraversalState.GRAB } +
            if (states.first() == TraversalState.GRAB) 1 else 0, "the ledge he left is not caught again: $states")
    }

    @Test
    fun SomethingCloseBehind_RefusesTheJump_AndHeHoldsOn() {
        hold(From.LADDER)
        val at = Vector3f(body.position)
        world.box("Pillar", Vector3f(-1f, 0f, 1f), Vector3f(1f, 6f, 2f))
        assertEquals(TraversalEvent.REFUSED, frame(jump = true))
        assertEquals(TraversalState.LADDER, c.state)
        assertEquals(MoveRefusalReason.BLOCKED, c.refusal?.reason)
        assertEquals(0f, at.distance(body.position), 1e-4f)
    }

    @Test
    fun Push_IsSmooth_AndLeavesAtTheTuningsSpeed() {
        hold(From.WALL)
        c.jumpBack.speed = 5f
        c.jumpBack.up = 3f
        val speeds = ArrayList<Vector3f>()
        speeds += Vector3f(body.velocity)
        frame(jump = true)
        speeds += Vector3f(body.velocity)
        while (body.kinematic) {
            frame()
            speeds += Vector3f(body.velocity)
        }
        assertEquals(-5f, speeds.last().z, 1e-3f)
        assertEquals(3f, speeds.last().y, STANDARD_GRAVITY * dt + 1e-3f)
        val change = speeds.zipWithNext { a, b -> a.distance(b) * dt }.max()
        assertTrue(change < 0.02f, "his step changes by $change m in a frame")
    }
}
