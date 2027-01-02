package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.ClimbableComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.MotionMath
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import kotlin.math.PI
import kotlin.math.abs

/** He stands on a deck that ends at z = 0, and the way down is on the +Z side. */
class GetDownTest {
    private val dt = 1f / 60f
    private val world = BoxWorld().apply { box("Floor", Vector3f(-10f, -1f, -10f), Vector3f(10f, 0f, 10f)) }
    private val step = TraversalStep(world)
    private val c = TraversalComponent()
    private var body = SlidingBody(Vector3f(), Vector3f())
    private val states = ArrayList<TraversalState>()

    private fun frame(crouch: Boolean = false, speed: Float = 0f, stick: Vector3f = Vector3f()): TraversalEvent {
        val input = TraversalInput(
            Vector3f(0f, 0f, 1f).rotateY(body.yaw), speed, !body.kinematic, false, stick, crouch,
            stick = Vector2f(stick.x, stick.z),
        )
        return step.update(c, body, input, dt).also { states += c.state }
    }

    private fun deck(height: Float, z: Float = -0.3f, yaw: Float = 0f) {
        world.box("Deck", Vector3f(-5f, 0f, -5f), Vector3f(5f, height, 0f))
        body = SlidingBody(Vector3f(0f, height, z), Vector3f()).also { it.face(yaw) }
    }

    private fun press(held: Int = 1) {
        frame()
        repeat(held) { frame(crouch = true) }
        repeat(60) { frame() }
    }

    private fun face(kind: ClimbKind, height: Float, wide: Float = 0.3f, z: Float = 0.1f) =
        world.box("Face", Vector3f(-wide, 0f, 0f), Vector3f(wide, height, z)).addComponent(ClimbableComponent(kind))

    @ParameterizedTest
    @CsvSource("1.9, -0.3", "2.2, -0.05", "2.2, -0.55", "3, -0.3")
    fun Crouch_AtAnEdge_GetsDownAndHangs(height: Float, z: Float) {
        deck(height, z)
        press()
        assertEquals(listOf(TraversalState.NONE, TraversalState.GET_DOWN, TraversalState.HANG), states.distinct())
        val hold = requireNotNull(c.hold)
        assertEquals(0f, body.position.distance(hold.feet(c.ledgeTuning)), 0.01f)
        assertEquals(c.ledgeTuning.wallGap, body.position.z, 0.01f)
        assertEquals(maxOf(height - 2f, c.ledgeTuning.minFootClearance), body.position.y, 0.01f)
        assertEquals(PI.toFloat(), abs(MotionMath.wrapAngle(body.yaw)), 0.01f)
    }

    @ParameterizedTest
    @ValueSource(strings = ["too far", "too low", "a run", "a fence", "no drop", "a deck in front"])
    fun Crouch_OnlyCrouches_Without(what: String) {
        deck(if (what == "too low") 1.7f else 3f, z = if (what == "too far") -0.7f else -0.3f)
        when (what) {
            "a fence" -> world.box("Fence", Vector3f(-5f, 3f, -0.05f), Vector3f(5f, 4f, 0f))
            "no drop" -> world.box("Next deck", Vector3f(-5f, 0f, 0f), Vector3f(5f, 3f, 5f))
            "a deck in front" -> world.box("Next deck", Vector3f(-5f, 0f, 0.4f), Vector3f(5f, 3.5f, 5f))
        }
        frame()
        repeat(40) { frame(crouch = true, speed = if (what == "a run") 3.2f else 0f) }
        assertEquals(listOf(TraversalState.NONE), states.distinct())
    }

    @Test
    fun CrouchHeldOnTheWayToTheEdge_DoesNotGetDown() {
        deck(3f, z = -2f)
        repeat(40) {
            frame(crouch = true, speed = 1.5f)
            body.position.z = minOf(body.position.z + 0.05f, -0.1f)
        }
        assertEquals(listOf(TraversalState.NONE), states.distinct())
    }

    @ParameterizedTest
    @ValueSource(floats = [0f, 60f, -60f, 120f, -120f, 180f])
    fun HeGetsDown_WhicheverWayHeFaces(degrees: Float) {
        deck(3f, yaw = Math.toRadians(degrees.toDouble()).toFloat())
        press()
        assertEquals(TraversalState.HANG, c.state)
        assertEquals(PI.toFloat(), abs(MotionMath.wrapAngle(body.yaw)), 0.01f)
    }

    @ParameterizedTest
    @EnumSource(value = ClimbKind::class, names = ["LADDER", "WALL"])
    fun AFaceUnderTheEdge_IsClimbedDown(kind: ClimbKind) {
        deck(4f)
        face(kind, 4f, wide = if (kind == ClimbKind.LADDER) 0.3f else 2f)
        press()
        val state = if (kind == ClimbKind.LADDER) TraversalState.LADDER else TraversalState.WALL_CLIMB
        assertEquals(listOf(TraversalState.NONE, TraversalState.GET_DOWN, state), states.distinct())
        assertEquals(0.1f + c.climbTuning.wallGap, body.position.z, 0.01f)
        repeat(600) { if (c.active) frame(stick = Vector3f(0f, 0f, 1f)) }
        assertEquals(TraversalState.NONE, c.state)
        assertEquals(0f, body.position.y, 0.05f)
    }

    @Test
    fun ALadderALittleAside_IsFound() {
        deck(4f)
        world.box("Ladder", Vector3f(0.2f, 0f, 0f), Vector3f(0.8f, 4f, 0.1f))
            .addComponent(ClimbableComponent(ClimbKind.LADDER))
        press()
        assertEquals(TraversalState.LADDER, c.state)
        assertEquals(0.5f, body.position.x, 0.1f)
    }

    @Test
    fun CrouchStillHeld_DoesNotLetGo_ButANewPressDoes() {
        deck(3f)
        press(held = 90)
        assertEquals(TraversalState.HANG, c.state)
        frame(crouch = true)
        assertEquals(TraversalState.DROP, c.state)
    }

    @Test
    fun TheStickHeldTowardTheDrop_DoesNothing_UntilItIsLetGo() {
        deck(3f)
        val forward = Vector3f(0f, 0f, 1f)
        frame(stick = forward)
        frame(crouch = true, speed = 1.5f, stick = forward)
        repeat(90) { frame(stick = forward) }
        assertEquals(TraversalState.HANG, c.state)
        frame()
        frame(stick = forward)
        assertEquals(TraversalState.DROP, c.state)
    }

    @Test
    fun TheHands_HoldTheEdge_ThenTheRungs() {
        deck(4f)
        face(ClimbKind.LADDER, 4f)
        frame()
        frame(crouch = true)
        val down = requireNotNull(c.descent)
        fun left(time: Float) = down.goals(time, c.ledgeTuning).first { it.name == TraversalGoals.LEFT_HAND }
        assertEquals(0f, left(0.2f).weight)
        assertEquals(1f, left(0.4f).weight)
        assertEquals(4f + c.ledgeTuning.palmUp, left(0.4f).position.y, 0.01f)
        assertEquals(3.75f, left(0.7f).position.y, 0.01f)
        assertTrue(left(0.7f).position.x < 0f, "his left, as he faces the ladder")
    }
}
