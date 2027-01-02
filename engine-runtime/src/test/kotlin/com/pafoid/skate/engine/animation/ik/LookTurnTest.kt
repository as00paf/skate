package com.pafoid.skate.engine.animation.ik

import org.joml.Matrix4f
import org.joml.Quaternionf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LookTurnTest {
    private val turn = LookTurn()
    private val posed = Matrix4f().translate(0f, 0.1f, 0f)

    /** Degrees about +Y shown for a target at [yaw] degrees. */
    private fun show(yaw: Float, dt: Float): Float {
        val head = Matrix4f(posed).rotateY(Math.toRadians(yaw.toDouble()).toFloat())
        turn.follow(posed, head, dt)
        return Math.toDegrees(2.0 * head.getNormalizedRotation(Quaternionf()).let { kotlin.math.atan2(it.y, it.w) })
            .toFloat()
    }

    @Test
    fun TargetThatJumps_IsFollowedInSmallSteps_AndReached() {
        show(-70f, Float.POSITIVE_INFINITY)
        val seen = listOf(-70f) + (1..90).map { show(70f, FRAME) }
        assertTrue(seen.zipWithNext().all { (a, b) -> b - a in 0f..4.1f }, "$seen")
        assertEquals(70f, seen.last(), 0.1f)
    }

    @Test
    fun SecondSolveOfAFrame_DoesNotTurnFurther() {
        show(0f, Float.POSITIVE_INFINITY)
        val first = show(60f, FRAME)
        assertEquals(first, show(60f, Float.NaN), 1e-3f)
        assertEquals(-first, show(-60f, Float.NaN), 1e-3f)
    }

    private companion object {
        const val FRAME = 1f / 60f
    }
}
