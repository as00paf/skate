package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs

/** Where a hand, its elbow and its shoulder are drawn, in the world. */
internal class DrawnHand(val at: Vector3f, val turn: Quaternionf, val elbow: Vector3f, val shoulder: Vector3f)

/**
 * The hands on their way to an edge he grabs. They go up in front of the wall and then over the edge, while the clip
 * would take them through the wall.
 */
internal class EdgeReach {
    /** A hand that is next at [at] and goes [speed] m/s, and its [elbow] as seen from the shoulder. */
    private class Start(val at: Vector3f, val speed: Vector3f, val turn: Quaternionf, val elbow: Vector3f) {
        /** Where the shoulder is next, if it goes on as it does. */
        val shoulder = Vector3f()

        /** Metres from the wall, set with the first goal. */
        var gap = Float.NaN
    }

    private val starts = HashMap<String, Start>()
    private var before: Map<String, DrawnHand> = emptyMap()
    private val body = Vector3f()
    private var seen = 0f
    private var from = 0f

    /**
     * The hands are [drawn] on the body at [feet], as the last frame showed them, [time] seconds into the grab. False
     * in its first frame: how fast the hands go shows in the next one.
     */
    fun follow(feet: Vector3f, drawn: Map<String, DrawnHand>, time: Float): Boolean {
        if (time == 0f) clear()
        val last = before
        val frame = (time - seen).coerceAtLeast(MIN_SECONDS)
        before = drawn
        seen = time
        body.set(feet)
        if (last.isEmpty()) return false
        if (starts.isEmpty()) from = time
        drawn.forEach { (name, hand) ->
            val was = last[name] ?: hand
            val start = starts.getOrPut(name) {
                val elbow = unit(Vector3f(hand.elbow).sub(hand.shoulder))
                val moves = Vector3f(hand.at).sub(was.at)
                Start(Vector3f(hand.at).add(moves), moves.div(frame), Quaternionf(hand.turn), elbow)
            }
            start.shoulder.set(hand.shoulder).mul(2f).sub(was.shoulder)
        }
        return true
    }

    /** From where the hand started to its [goal] on the edge, which it is at after [duration]. */
    fun toward(goal: TraversalGoal, normal: Vector3f, time: Float, duration: Float): TraversalGoal {
        val start = starts[goal.name] ?: return goal
        val share = ((time - from) / (duration - from).coerceAtLeast(MIN_SECONDS)).coerceIn(0f, 1f)
        val off = Vector3f(start.at).fma(goesOn(share, duration), start.speed).sub(goal.position)
        val out = off.dot(normal)
        val up = off.y
        off.fma(-out, normal).setComponent(1, 0f)
        val risen = MotionWarp.progress(0f, UP, share)
        val over = MotionWarp.progress(OVER, 1f, share)
        val lands = MotionWarp.progress(UP, 1f, share)
        val height = up * (1f - risen) + CLEAR * risen * (1f - lands)
        if (start.gap.isNaN()) start.gap = out.coerceIn(0f, HAND)
        val clear = start.gap + (HAND - start.gap) * MotionWarp.progress(0f, AWAY, share)
        val gap = maxOf(out * (1f - over), clear * (1f - lands))
        val place = Vector3f(goal.position).fma(1f - over, off).fma(gap, normal).add(0f, height, 0f)
        val aside = aside(goal, normal)
        val wide = ROUND - Vector3f(place).sub(start.shoulder).dot(aside)
        val passes = 1f - MotionWarp.ease(abs(place.y - start.shoulder.y) / PASSES)
        place.fma(wide.coerceAtLeast(0f) * passes * MotionWarp.progress(0f, AWAY, share) * (1f - lands), aside)
        val turn = goal.rotation?.let { Quaternionf(start.turn).slerp(it, MotionWarp.ease(share)) }
        val bend = elbow(start, aside, normal, share).add(start.shoulder)
        return TraversalGoal(goal.name, place, 1f, turn, bend = bend)
    }

    /** Seconds the hand still goes as fast as it did: it slows down until [OVER]. */
    private fun goesOn(share: Float, duration: Float): Float {
        val slows = share.coerceAtMost(OVER)
        return (slows - slows * slows / (2f * OVER)) * (duration - from)
    }

    /** Away from the other hand, along the edge. */
    private fun aside(goal: TraversalGoal, normal: Vector3f): Vector3f {
        val off = Vector3f(goal.position).sub(body).setComponent(1, 0f)
        return unit(off.fma(-off.dot(normal), normal))
    }

    /** Where the elbow points from the shoulder: back as the hand goes up past it, then to the side as in a hang. */
    private fun elbow(start: Start, aside: Vector3f, normal: Vector3f, share: Float): Vector3f {
        val back = Vector3f(start.elbow).lerp(normal, MotionWarp.progress(0f, BACK, share))
        return back.lerp(aside, MotionWarp.progress(UP, 1f, share))
    }

    private fun unit(v: Vector3f): Vector3f = if (v.lengthSquared() > 0f) v.normalize() else v

    fun clear() {
        starts.clear()
        before = emptyMap()
    }

    private companion object {
        const val MIN_SECONDS = 1e-3f

        /**
         * Shares of the reach: by [AWAY] the fingers are clear of the wall, by [UP] the hands are over the edge, and
         * only then they come down on it. Until [OVER] they slow down from the way they were going.
         */
        const val AWAY = 0.2f
        const val UP = 0.7f
        const val OVER = 0.3f

        /** By this share the elbows point back. */
        const val BACK = 0.36f

        /** Metres over the edge the hands come down from. */
        const val CLEAR = 0.06f

        /** Metres from the wall to the wrist of a hand that is not over the edge yet: the fingers go before it. */
        const val HAND = 0.22f

        /**
         * Metres a hand stays to the side of its shoulder as it goes up past it, from [PASSES] metres under it to as
         * much over it: closer the arm would have to fold up, and the elbow would flip.
         */
        const val ROUND = 0.2f
        const val PASSES = 0.45f
    }
}
