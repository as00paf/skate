package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.ClimbableComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.STANDARD_GRAVITY
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.sqrt

/** Off the end of monkey bars and the top of a pole. */
class StepOffTest {
    private val dt = 1f / 60f
    private val north = Vector3f(0f, 0f, 1f)

    private fun BoxWorld.climbable(kind: ClimbKind, low: Vector3f, high: Vector3f) =
        box("$kind ${low.z}", low, high).addComponent(ClimbableComponent(kind))

    private fun BoxWorld.bars(from: Float, to: Float) =
        climbable(ClimbKind.BARS, Vector3f(-0.4f, 2.4f, from), Vector3f(0.4f, 2.5f, to))

    private fun BoxWorld.floor(from: Float, top: Float = 0f) =
        box("Floor $from", Vector3f(-5f, top - 0.5f, from), Vector3f(5f, top, from + 5f))

    private class Held(val c: TraversalComponent, val body: SlidingBody)

    private fun BoxWorld.along(move: Vector3f = north, frames: Int = 300): Held {
        val step = TraversalStep(this)
        val c = TraversalComponent()
        val body = SlidingBody(Vector3f(0f, 0.5f, 0f), Vector3f())
        fun input(stick: Vector3f) = TraversalInput(north, 0f, grounded = false, jumpPressed = false, move = stick)
        assertEquals(TraversalEvent.STARTED, step.update(c, body, input(Vector3f()), dt))
        var left = frames
        while (c.active && left-- > 0) step.update(c, body, input(move), dt)
        return Held(c, body)
    }

    private fun SlidingBody.landsAt(floor: Float): Float {
        val fall = sqrt(velocity.y * velocity.y + 2f * STANDARD_GRAVITY * (position.y - floor))
        return position.z + velocity.z * (velocity.y + fall) / STANDARD_GRAVITY
    }

    @Test
    fun Bars_AGapUpTo60cmIsCrossed_AWiderOneIsNot() {
        for ((gap, end) in listOf(0.2f to 5f, 0.6f to 5f, 0.7f to 2f)) {
            val held = BoxWorld().apply {
                bars(-1f, 2f)
                bars(2f + gap, 5f)
            }.along()
            assertEquals(end, held.body.position.z, 0.05f, "a gap of $gap m, over a pit")
            assertEquals(TraversalState.BARS, held.c.state, "he holds on at the last end")
        }
    }

    @Test
    fun Bars_AtTheirEndHeStepsOffOntoAFloorInReach() {
        for ((from, top) in listOf(0f to 0f, 3f to 0f, 4.1f to 0f, 3.5f to -0.25f, 3.5f to 0.55f)) {
            val held = BoxWorld().apply {
                bars(-1f, 3f)
                floor(from, top)
            }.along()
            val what = "a floor from $from m at $top"
            assertEquals(TraversalState.NONE, held.c.state, what)
            val lands = held.body.landsAt(top)
            assertTrue(lands in maxOf(from, 3f) + 0.25f..maxOf(from, 3f) + 0.8f, "$what: lands at $lands")
        }
    }

    @Test
    fun Bars_HeHoldsOn_WhereTheFloorIsTooFarOrLowOrHigh_OrTaken() {
        val worlds = mapOf<String, BoxWorld.() -> Unit>(
            "too far" to { floor(4.4f) },
            "too low" to { floor(0f, -0.4f) },
            "too high" to { floor(3.5f, 0.7f) },
            "a wall on it" to {
                floor(0f)
                box("Wall", Vector3f(-2f, 0f, 3.4f), Vector3f(2f, 3f, 4f))
            },
        )
        for ((why, build) in worlds) {
            val held = BoxWorld().apply {
                bars(-1f, 3f)
                build()
            }.along()
            assertEquals(TraversalState.BARS, held.c.state, why)
        }
    }

    @Test
    fun Bars_SlantingOffTheirSide_HeKeepsAlongThem() {
        val slant = Vector3f(0.5f, 0f, 1f).normalize()
        val held = BoxWorld().apply {
            bars(-1f, 8f)
            floor(0f)
        }.along(slant, frames = 150)
        assertEquals(TraversalState.BARS, held.c.state)
        assertTrue(held.body.position.z > 4f, "${held.body.position}")
    }

    private fun BoxWorld.offPole(stick: Vector3f = north): ClipMove? {
        val pole = climbable(ClimbKind.POLE, Vector3f(-0.075f, 0f, 0.3f), Vector3f(0.075f, 3f, 0.45f))
        val hold = ClimbHold(ClimbKind.POLE, Vector3f(0f, 0f, -1f), Vector3f(0f, 1.1f, 0f), pole)
        val t = ClimbTuning()
        val onPole = ClimbPlanner.ontoPole(hold, t, Probe(this))
        return StepOffPlanner.offPole(onPole, stick, MoveClips.STEP_UP, t, LedgeTuning(), Probe(this))
    }

    @Test
    fun Pole_StepsRoundItOntoADeck_ByTheSideOfTheStick() {
        for ((side, stick) in listOf(1f to Vector3f(0.3f, 0f, 1f), -1f to Vector3f(-0.3f, 0f, 1f))) {
            val move = checkNotNull(BoxWorld().apply { floor(1f, 1.2f) }.offPole(stick))
            val path = move.path.map { it.position }
            val beside = path.minBy { abs(it.z - 0.375f) }
            assertTrue(beside.x * side >= 0.3f, "past the pole at $beside")
            assertTrue(path.filter { it.z > 0.75f }.all { it.y > 1.15f }, "his feet come over the edge")
            assertEquals(0f, path.last().distance(Vector3f(0f, 1.2f, 1.35f)), 0.06f, "onto ${path.last()}")
        }
    }

    @Test
    fun Pole_PassesItOnTheFreeSide() {
        val move = BoxWorld().apply {
            floor(1f, 1.2f)
            box("Post", Vector3f(0.2f, 0f, 0.2f), Vector3f(0.5f, 4f, 0.5f))
        }.offPole(Vector3f(0.3f, 0f, 1f))
        assertTrue(checkNotNull(move).path.minOf { it.position.x } <= -0.3f, "the other side")
    }

    @Test
    fun Pole_HeHoldsOn_WithoutADeckInReach() {
        val decks = mapOf<String, BoxWorld.() -> Unit>(
            "a pit" to { }, "too far" to { floor(1.3f, 1.2f) }, "too low" to { floor(1f, 0.4f) },
            "too high" to { floor(1f, 1.5f) },
            "no room" to {
                floor(1f, 1.2f)
                box("Roof", Vector3f(-2f, 2.2f, 1f), Vector3f(2f, 2.4f, 3f))
            },
        )
        for ((why, build) in decks) assertEquals(null, BoxWorld().apply(build).offPole(), why)
    }
}
