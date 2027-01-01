package com.pafoid.skate.engine.gameplay.gait

import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.gameplay.gait.GaitClip.Companion.KEYS
import com.pafoid.skate.engine.gameplay.ik.LegIk
import com.pafoid.skate.engine.gameplay.ik.Sole
import com.pafoid.skate.engine.gameplay.ik.SolePoint
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.exp

/** Keys in which a foot is planted; [last] is past the end of the clip when they go round. */
internal data class Stance(val first: Int, val last: Int) {
    val keys: Int get() = last - first

    fun holds(key: Int): Boolean = Math.floorMod(key - first, KEYS) <= keys

    /** Share of the clip from [key] to the nearest key in which the foot is planted. */
    fun away(key: Int): Float {
        val since = Math.floorMod(key - first, KEYS) - keys
        return if (since <= 0) 0f else minOf(since, KEYS - keys - since).toFloat() / KEYS
    }
}

/** What one leg does in a clip, by key. Model space, clip seconds. */
internal class GaitLeg(gait: GaitClip, leg: LegIk) {
    private val sole = Sole(gait.skeleton, leg)
    val root = sole.root
    val mid = sole.mid
    val end = sole.end
    val hips: List<Vector3f>
    val ankles: List<Vector3f>
    val turns: List<Quaternionf>

    /** From the line between hip joint and ankle to the knee. */
    val bends: List<Vector3f>

    /** Of the hip joint to the ankle when the leg is straight. */
    val length: Float

    /** Height of the lowest point of the sole. */
    val lowest: FloatArray

    /** How fast the part of the sole that is on the ground moves. */
    private val slips: List<Vector3f>

    init {
        val points = gait.locals.map { pose ->
            List(sole.count) { SolePoint() }.also { sole.place(gait.parents, pose, Matrix4f(), it) }.map { it.at }
        }
        fun joints(bone: Int) = gait.locals.map { IkSolvers.globalOf(gait.parents, it, bone) }
        val feet = joints(end)
        hips = joints(root).map { it.getTranslation(Vector3f()) }
        ankles = feet.map { it.getTranslation(Vector3f()) }
        turns = feet.map { it.getUnnormalizedRotation(Quaternionf()).normalize() }
        val knees = joints(mid).map { it.getTranslation(Vector3f()) }
        length = hips[0].distance(knees[0]) + knees[0].distance(ankles[0])
        bends = List(KEYS) { key ->
            val leg = Vector3f(ankles[key]).sub(hips[key])
            val knee = Vector3f(knees[key]).sub(hips[key])
            knee.fma(-knee.dot(leg) / leg.lengthSquared(), leg)
        }
        lowest = FloatArray(KEYS) { key -> points[key].minOf { it.y } }
        slips = List(KEYS) { key -> slip(points, key, gait.clip.duration) }
    }

    private fun slip(points: List<List<Vector3f>>, key: Int, duration: Float): Vector3f {
        val before = points[Math.floorMod(key - 1, KEYS)]
        val after = points[Math.floorMod(key + 1, KEYS)]
        val out = Vector3f()
        var total = 0f
        points[key].forEachIndexed { i, point ->
            val weight = exp((lowest[key] - point.y) / (length * TOUCHES))
            out.fma(weight, Vector3f(after[i]).sub(before[i]))
            total += weight
        }
        return out.div(total).mul(KEYS / (2f * duration)).setComponent(1, 0f)
    }

    private fun near(key: Int) = lowest[key] < lowest.min() + length * NEAR

    /** The way the foot goes while it is near the ground. */
    fun push(): Vector3f = slips.filterIndexed { key, _ -> near(key) }.fold(Vector3f()) { sum, slip -> sum.add(slip) }

    fun slipAlong(way: Vector3f): FloatArray = FloatArray(KEYS) { slips[it].dot(way) }

    /** m/s the clip's planted foot goes backwards with; null when it never does. */
    fun paceAlong(way: Vector3f): Float? {
        val back = slipAlong(way).filterIndexed { key, slip -> near(key) && slip < 0f }.sorted()
        return back.getOrNull(back.size / 2)?.let { -it }
    }

    /** The longest time the foot is near the ground and goes backwards at about [pace]. */
    fun stance(way: Vector3f, pace: Float): Stance? {
        val slips = slipAlong(way)
        fun planted(key: Int) = Math.floorMod(key, KEYS).let { near(it) && slips[it] < -pace * PLANTED_PACE }
        return (0 until KEYS).filter { planted(it) && !planted(it - 1) }.map { first ->
            var last = first
            while (last - first < KEYS && planted(last + 1)) last++
            Stance(first, last)
        }.maxByOrNull { it.keys }
    }

    private companion object {
        /** Shares of the leg. */
        const val TOUCHES = 0.003f
        const val NEAR = 0.045f
        const val PLANTED_PACE = 0.5f
    }
}
