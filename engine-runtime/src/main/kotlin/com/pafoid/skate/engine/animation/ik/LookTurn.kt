package com.pafoid.skate.engine.animation.ik

import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.sqrt

/** How far a head is turned from its animated pose: it follows its target no faster than a neck can turn. */
internal class LookTurn {
    /** In the animated head's own frame. */
    private val shown = Quaternionf()
    private val before = Quaternionf()

    /** Seconds from [before] to [shown]. */
    private var seconds = Float.POSITIVE_INFINITY

    val shows: Boolean get() = angleOf(shown) > DONE

    /**
     * [posed] is the head's animated local transform, [looking] the one that looks at the target; it gets what to show
     * [dt] seconds after the last one. NaN: the same moment again, with a newer target.
     */
    fun follow(posed: Matrix4f, looking: Matrix4f, dt: Float) {
        if (!dt.isNaN()) {
            before.set(shown)
            seconds = dt
        }
        val own = posed.getUnnormalizedRotation(Quaternionf()).normalize()
        val goal = Quaternionf(own).conjugate().mul(looking.getUnnormalizedRotation(Quaternionf()).normalize())
        if (goal.dot(before) < 0f) goal.mul(-1f)
        val left = angleOf(Quaternionf(before).conjugate().mul(goal))
        val step = minOf(MAX_SPEED, sqrt(2f * BRAKING * left)) * seconds
        if (seconds.isInfinite() || left <= step) shown.set(goal) else before.slerp(goal, step / left, shown)
        val scale = looking.getScale(Vector3f())
        looking.translationRotateScale(looking.getTranslation(Vector3f()), own.mul(shown), scale)
    }

    private fun angleOf(turn: Quaternionf) = 2f * acos(abs(turn.w).coerceAtMost(1f))

    private companion object {
        const val DEGREE = (PI / 180).toFloat()

        /** Radians per second. */
        const val MAX_SPEED = 240f * DEGREE

        /** Radians per second squared. */
        const val BRAKING = 3000f * DEGREE
        const val DONE = 0.1f * DEGREE
    }
}
