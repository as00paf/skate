package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.gameplay.MotionMath
import org.joml.Vector3f
import org.joml.Vector3fc
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A smooth line through a path's points, measured in metres from the first point. A distance past the end comes round
 * again on a [loop], and stays at the end otherwise.
 */
class DrivingLine private constructor(
    private val samples: List<Vector3f>,
    private val spacing: Float,
    val loop: Boolean,
) {
    val length: Float = spacing * if (loop) samples.size else samples.size - 1

    private val bends = FloatArray(samples.size, ::measureBend)

    fun wrap(distance: Float): Float = if (loop) distance.mod(length) else distance.coerceIn(0f, length)

    fun pointAt(distance: Float, out: Vector3f = Vector3f()): Vector3f {
        val place = wrap(distance) / spacing
        val i = floor(place).toInt()
        return out.set(sample(i)).lerp(sample(i + 1), place - i)
    }

    /** Direction of the line at [distance], seen from above, in radians. */
    fun yawAt(distance: Float): Float {
        val i = floor(wrap(distance) / spacing).toInt().coerceAtMost(if (loop) samples.size - 1 else samples.size - 2)
        return MotionMath.yawOfDirection(sample(i + 1).sub(sample(i), Vector3f()))
    }

    /** One over the bend's radius at [distance], in 1/m, seen from above: positive turns left, 0 is straight. */
    fun bendAt(distance: Float): Float = bends[index((wrap(distance) / spacing).roundToInt())]

    /** The distance along the whole line closest to [position]. */
    fun nearest(position: Vector3fc): Float = nearest(position, 0, if (loop) samples.size else samples.size - 1)

    /** The distance closest to [position] at most [reach] metres of line away from [around]. */
    fun nearest(position: Vector3fc, around: Float, reach: Float): Float {
        val from = floor((around - reach) / spacing).toInt()
        val to = ceil((around + reach) / spacing).toInt()
        return if (loop) {
            nearest(position, from, to)
        } else {
            nearest(position, from.coerceIn(0, samples.size - 2), to.coerceIn(1, samples.size - 1))
        }
    }

    private fun nearest(position: Vector3fc, from: Int, to: Int): Float {
        var best = Float.POSITIVE_INFINITY
        var place = 0f
        val along = Vector3f()
        val offset = Vector3f()
        for (i in from until to) {
            val start = sample(i)
            sample(i + 1).sub(start, along)
            position.sub(start, offset)
            val share = (offset.dot(along) / along.lengthSquared()).coerceIn(0f, 1f)
            val gap = offset.fma(-share, along).lengthSquared()
            if (gap < best) {
                best = gap
                place = i + share
            }
        }
        return wrap(place * spacing)
    }

    private fun measureBend(i: Int): Float {
        if (!loop && (i < BEND_REACH || i >= samples.size - BEND_REACH)) return 0f
        val here = sample(i)
        val before = MotionMath.yawOfDirection(here.sub(sample(i - BEND_REACH), Vector3f()))
        val after = MotionMath.yawOfDirection(sample(i + BEND_REACH).sub(here, Vector3f()))
        return MotionMath.wrapAngle(after - before) / (BEND_REACH * spacing)
    }

    private fun sample(i: Int): Vector3f = samples[index(i)]

    private fun index(i: Int): Int = if (loop) i.mod(samples.size) else i.coerceIn(0, samples.size - 1)

    companion object {
        private const val SPACING = 2f
        private const val CURVE_STEP = 0.5f

        /** Samples on each side of a place its bend is measured over. */
        private const val BEND_REACH = 2
        private const val MIN_SAMPLES = 8
        private const val MIN_GAP = 0.01f
        private const val CENTRIPETAL = 0.5f

        /** Null when [points] has fewer than two different points, or three for a [loop]. */
        fun through(points: List<Vector3f>, loop: Boolean): DrivingLine? {
            val marks = mutableListOf<Vector3f>()
            for (point in points) if (marks.isEmpty() || marks.last().distance(point) > MIN_GAP) marks += point
            if (loop && marks.size > 1 && marks.first().distance(marks.last()) <= MIN_GAP) marks.removeLast()
            if (marks.size < if (loop) 3 else 2) return null
            return evenly(curve(marks, loop), loop)
        }

        /** Halfway along the curve from point [i] of [points] to the next one: a point there hardly moves the line. */
        fun halfway(points: List<Vector3f>, loop: Boolean, i: Int): Vector3f {
            val stretch = Stretch(points, loop, i)
            return stretch.at(0.5f).takeIf { it.isFinite } ?: Vector3f(stretch.a).lerp(stretch.b, 0.5f)
        }

        private fun curve(marks: List<Vector3f>, loop: Boolean): List<Vector3f> {
            val line = mutableListOf<Vector3f>()
            val last = marks.lastIndex
            for (i in 0..if (loop) last else last - 1) {
                val stretch = Stretch(marks, loop, i)
                val steps = ceil(stretch.a.distance(stretch.b) / CURVE_STEP).toInt().coerceAtLeast(1)
                for (step in 0 until steps) line += stretch.at(step.toFloat() / steps)
            }
            line += Vector3f(if (loop) marks.first() else marks.last())
            return line
        }

        /** The curve from point [i] of [marks] to the next one. */
        private class Stretch(marks: List<Vector3f>, loop: Boolean, i: Int) {
            val a = marks[i]
            val b = marks[(i + 1) % marks.size]
            private val before = if (loop || i > 0) marks[(i - 1).mod(marks.size)] else Vector3f(a).mul(2f).sub(b)
            private val after =
                if (loop || i + 2 < marks.size) marks[(i + 2) % marks.size] else Vector3f(b).mul(2f).sub(a)

            fun at(share: Float): Vector3f = between(before, a, b, after, share)
        }

        /** Centripetal Catmull-Rom from [a] to [b]: no loops or overshoot however uneven the points are. */
        private fun between(before: Vector3f, a: Vector3f, b: Vector3f, after: Vector3f, share: Float): Vector3f {
            val t1 = before.distance(a).pow(CENTRIPETAL)
            val t2 = t1 + a.distance(b).pow(CENTRIPETAL)
            val t3 = t2 + b.distance(after).pow(CENTRIPETAL)
            val t = t1 + (t2 - t1) * share
            val ab = Vector3f(a).lerp(b, share)
            val first = Vector3f(before).lerp(a, t / t1).lerp(ab, t / t2)
            val second = ab.lerp(Vector3f(b).lerp(after, (t - t2) / (t3 - t2)), (t - t1) / (t3 - t1))
            return first.lerp(second, share)
        }

        private fun evenly(line: List<Vector3f>, loop: Boolean): DrivingLine {
            val marks = FloatArray(line.size)
            for (i in 1 until line.size) marks[i] = marks[i - 1] + line[i].distance(line[i - 1])
            val total = marks.last()
            val parts = (total / SPACING).roundToInt().coerceAtLeast(MIN_SAMPLES)
            val spacing = total / parts
            var at = 1
            val samples = (0 until if (loop) parts else parts + 1).map { i ->
                val wanted = i * spacing
                while (at < line.lastIndex && marks[at] < wanted) at++
                val gap = marks[at] - marks[at - 1]
                val share = if (abs(gap) > 0f) ((wanted - marks[at - 1]) / gap).coerceIn(0f, 1f) else 0f
                Vector3f(line[at - 1]).lerp(line[at], share)
            }
            return DrivingLine(samples, spacing, loop)
        }
    }
}

/** The point [side] metres to the left of the line at [distance]. */
fun DrivingLine.pointBeside(distance: Float, side: Float): Vector3f {
    val yaw = yawAt(distance)
    return pointAt(distance).add(side * cos(yaw), 0f, -side * sin(yaw))
}

/** Metres from [from] on to [to]: on a loop the shorter way round, negative when [to] is behind. */
internal fun DrivingLine.between(from: Float, to: Float): Float {
    val ahead = to - from
    return if (loop) ahead - length * (ahead / length).roundToInt() else ahead
}
