package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TraversalPoseTest {
    private val dt = 1f / 60f

    private fun clip(duration: Float, side: Float = 0f) =
        MoveClip("clip", duration, MoveClips.LADDER.path, emptyList(), sideTravel = side)

    private fun at(state: TraversalState, time: Float) = TraversalComponent().also {
        it.state = state
        it.time = time
    }

    @Test
    fun ClipTime_FollowsTheMove() {
        assertEquals(0.8f, TraversalPose.clipTime(at(TraversalState.STEP_UP, 0.8f), clip(1.4f)), 1e-4f)
        val end = TraversalPose.clipTime(at(TraversalState.STEP_UP, 1.4f), clip(1.4f))
        assertTrue(end < 1.4f, "the end does not start over")
        assertEquals(0.5f, TraversalPose.clipTime(at(TraversalState.LADDER, 1.5f), clip(1f)), 1e-4f)
        val below = TraversalPose.clipTime(at(TraversalState.LADDER, -0.25f), clip(1f))
        assertEquals(0.75f, below, 1e-4f, "climbed down past the start")
        val climb = at(TraversalState.CLIMB_UP, 0.35f).also { it.path = MovePath(MoveClips.STEP_UP.path, 0.7f) }
        assertEquals(2f, TraversalPose.clipTime(climb, clip(4f)), 1e-4f, "half the climb, half the clip")
        val shimmy = at(TraversalState.SHIMMY, 0.4f)
        assertEquals(1f, TraversalPose.clipTime(shimmy, clip(2f, side = -0.8f)), 1e-4f, "0.4 m of a 0.8 m hop")
        assertTrue(TraversalPose.clipTime(shimmy, clip(2f)).isNaN(), "a hop in place plays on by itself")
    }

    @Test
    fun AHand_HoldsItsPlace_ReachesOn_AndHoldsAgain() {
        val world = BoxWorld().also { it.box("Wall", Vector3f(-3f, 0f, 1f), Vector3f(3f, 3f, 2f)) }
        val hold = ClimbHold(ClimbKind.WALL, Vector3f(0f, 0f, -1f), Vector3f(0f, 0f, 0.7f), null)
        val shoulder = Vector3f()
        var arm = 5f
        fun frames(count: Int, from: Vector3f, step: Vector3f): TraversalGoal {
            var goal: TraversalGoal? = null
            repeat(count) {
                from.add(step)
                val limbs = mapOf(TraversalGoals.LEFT_HAND to LimbPlace(from, shoulder, arm))
                goal = ClimbPlanner.grips(hold, limbs, dt, ClimbPlanner.gripProbe(hold, world, -1, null)).single()
            }
            return goal.orFail()
        }
        val hand = Vector3f(0.2f, 1.5f, 0.8f)
        shoulder.set(hand)
        val holding = frames(20, hand, Vector3f(0f, 0.002f, 0f))
        assertEquals(1f, holding.weight)
        assertEquals(0.95f, holding.position.z, 1e-3f, "on the wall")
        assertEquals(1.502f, holding.position.y, 1e-3f, "the clip's drift does not drag it along")

        val reaching = frames(12, hand, Vector3f(0f, 0.03f, 0f))
        assertEquals(0f, reaching.weight, "the clip has the hand")

        val again = frames(12, hand, Vector3f())
        assertEquals(1f, again.weight)
        assertEquals(hand.y, again.position.y, 1e-3f, "holds where it stopped, in the air or not")

        shoulder.set(0.2f, hand.y + 0.5f, 0.95f)
        arm = 0.45f
        assertEquals(0f, frames(12, hand, Vector3f()).weight, "out of reach it lets go")

        arm = 5f
        val overTheTop = frames(30, Vector3f(0.2f, 3.4f, 0.8f), Vector3f())
        assertEquals(0f, overTheTop.weight, "no wall there")
    }
}
