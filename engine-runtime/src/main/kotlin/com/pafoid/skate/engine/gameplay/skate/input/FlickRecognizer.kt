package com.pafoid.skate.engine.gameplay.skate.input
import com.pafoid.skate.engine.input.InputHistory
import kotlinx.serialization.Serializable
import org.joml.Vector2f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** By how far the stick turned around the centre. */
enum class FlickShape { LINE, QUARTER_CIRCLE, HALF_CIRCLE }

/**
 * @param sector where the stick ended, 0 = up (+Y) then clockwise
 * @param speed stick units per second over the gesture
 * @param sweepDeg signed turn around the centre, + counter-clockwise
 */
data class Flick(val sector: Int, val direction: Vector2f, val speed: Float, val shape: FlickShape, val sweepDeg: Float)

@Serializable
data class FlickSettings(
    val windowSec: Float = 0.25f,
    /** 0..1 from the centre. */
    val endRadius: Float = 0.8f,
    /** Closer samples do not count toward the turn (their angle is noise) and break it. */
    val deadZone: Float = 0.25f,
    /** Stick units over the window. */
    val minTravel: Float = 0.6f,
    val minSpeed: Float = 3f,
    val sectors: Int = 8,
    val quarterCircleDeg: Float = 60f,
    val halfCircleDeg: Float = 135f,
    /** Degrees between two samples above which it is a move straight across (keys jumping from K to I+J), not a circle. */
    val maxStepDeg: Float = 100f,
)

/**
 * A flick is a fast stick move that ends near the edge; its shape is how far it turned around the centre. Keeps its
 * sample buffers between calls to avoid allocation. Not thread safe.
 */
class FlickRecognizer(var settings: FlickSettings = FlickSettings()) {

    private var t = FloatArray(64)
    private var x = FloatArray(64)
    private var y = FloatArray(64)
    private var count = 0

    /** Null when there is none. */
    fun recognize(history: InputHistory, source: String): Flick? {
        count = 0
        history.forEachSample(source, settings.windowSec) { time, sx, sy -> add(time, sx, sy) }
        return recognizeBuffered()
    }

    /** Samples oldest first. */
    fun recognize(times: List<Float>, points: List<Vector2f>): Flick? {
        require(times.size == points.size) { "one time per point" }
        count = 0
        val end = times.lastOrNull() ?: return null
        times.indices.filter { end - times[it] <= settings.windowSec }.forEach { add(times[it], points[it].x, points[it].y) }
        return recognizeBuffered()
    }

    private fun add(time: Float, sx: Float, sy: Float) {
        if (count == t.size) {
            t = t.copyOf(count * 2); x = x.copyOf(count * 2); y = y.copyOf(count * 2)
        }
        t[count] = time; x[count] = sx; y[count] = sy
        count++
    }

    private fun recognizeBuffered(): Flick? {
        val s = settings
        if (count < 2) return null
        val last = count - 1
        val endRadius = length(x[last], y[last])
        if (endRadius < s.endRadius) return null
        val duration = t[last] - t[0]
        if (duration <= 0f) return null

        var travel = 0f
        var sweep = 0.0
        var previousAngle = Double.NaN
        for (i in 0 until count) {
            if (i > 0) travel += length(x[i] - x[i - 1], y[i] - y[i - 1])
            if (length(x[i], y[i]) < s.deadZone) {
                // Through the centre the angle jumps; the turn starts over on the other side.
                previousAngle = Double.NaN
                continue
            }
            val angle = atan2(y[i].toDouble(), x[i].toDouble())
            if (!previousAngle.isNaN()) {
                val step = wrap(angle - previousAngle)
                if (abs(Math.toDegrees(step)) > s.maxStepDeg) sweep = 0.0 else sweep += step
            }
            previousAngle = angle
        }
        val speed = travel / duration
        if (travel < s.minTravel || speed < s.minSpeed) return null

        val sweepDeg = Math.toDegrees(sweep).toFloat()
        val shape = when {
            abs(sweepDeg) >= s.halfCircleDeg -> FlickShape.HALF_CIRCLE
            abs(sweepDeg) >= s.quarterCircleDeg -> FlickShape.QUARTER_CIRCLE
            else -> FlickShape.LINE
        }
        return Flick(sector(x[last], y[last]), Vector2f(x[last], y[last]).div(endRadius), speed, shape, sweepDeg)
    }

    /** 0 = +Y (up), counted clockwise. */
    fun sector(dx: Float, dy: Float): Int {
        val n = settings.sectors.coerceAtLeast(1)
        val clockwiseFromUp = atan2(dx.toDouble(), dy.toDouble())
        return (clockwiseFromUp / (2 * PI / n)).roundToInt().mod(n)
    }

    private fun length(a: Float, b: Float) = sqrt(a * a + b * b)

    private fun wrap(a: Double): Double {
        var v = a
        while (v > PI) v -= 2 * PI
        while (v <= -PI) v += 2 * PI
        return v
    }
}
