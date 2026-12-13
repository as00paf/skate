package com.pafoid.skate.engine.animation

import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Clip seconds. Inside the window the root motion is bent so that the root at [end] lands on the target [name]. */
data class WarpWindow(
    val name: String,
    val start: Float,
    val end: Float,
    val horizontal: Boolean = true,
    val vertical: Boolean = false,
    val yaw: Boolean = true,
)

/**
 * A target further away is reached only up to the limit, and [WarpError.clamped] reports it so gameplay can refuse the
 * move instead. [minDistance] is metres.
 */
data class WarpLimits(val stretch: Float = 0.3f, val maxYawDegrees: Float = 45f, val minDistance: Float = 0.25f)

/** Metres, radians about +Y, seconds. */
data class WarpPoint(val time: Float, val position: Vector3f, val yaw: Float = 0f) {
    fun copy(): WarpPoint = WarpPoint(time, Vector3f(position), yaw)
}

data class WarpError(val translation: Vector3f, val yaw: Float, val clamped: Boolean)

object MotionWarp {
    fun ease(u: Float): Float {
        val x = u.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    fun progress(from: Float, end: Float, time: Float): Float = if (end <= from) (if (time >= end) 1f else 0f) else ease((time - from) / (end - from))

    /** [authoredFrom] is where the root is when the warp starts: the limit scales with the authored distance. */
    fun error(window: WarpWindow, authoredFrom: WarpPoint, authoredEnd: WarpPoint, target: WarpPoint, limits: WarpLimits = WarpLimits()): WarpError {
        val e = Vector3f(target.position).sub(authoredEnd.position)
        if (!window.horizontal) { e.x = 0f; e.z = 0f }
        if (!window.vertical) e.y = 0f
        val moved = Vector3f(authoredEnd.position).sub(authoredFrom.position)
        if (!window.horizontal) { moved.x = 0f; moved.z = 0f }
        if (!window.vertical) moved.y = 0f
        val maxMove = limits.stretch * maxOf(moved.length(), limits.minDistance)
        var clamped = false
        if (e.length() > maxMove) { e.normalize(maxMove); clamped = true }
        var yaw = if (window.yaw) wrap(target.yaw - authoredEnd.yaw) else 0f
        val maxYaw = Math.toRadians(limits.maxYawDegrees.toDouble()).toFloat()
        if (abs(yaw) > maxYaw) { yaw = yaw.coerceIn(-maxYaw, maxYaw); clamped = true }
        return WarpError(e, yaw, clamped)
    }

    /** Linear, held at the ends. [path] is sorted by time. */
    fun sample(path: List<WarpPoint>, time: Float): WarpPoint {
        require(path.isNotEmpty()) { "empty path" }
        if (time <= path.first().time) return path.first().copy()
        if (time >= path.last().time) return path.last().copy()
        val i = path.indexOfLast { it.time <= time }
        val a = path[i]
        val b = path[i + 1]
        val u = if (b.time > a.time) (time - a.time) / (b.time - a.time) else 0f
        return WarpPoint(time, Vector3f(a.position).lerp(b.position, u), a.yaw + wrap(b.yaw - a.yaw) * u)
    }

    /**
     * Windows apply in start order, so chained windows start where the previous one landed. After a window the rest of
     * the path is carried along: moved by the error and turned by the yaw error about the landing point.
     */
    fun solve(path: List<WarpPoint>, windows: List<WarpWindow>, targets: Map<String, WarpPoint>, limits: WarpLimits = WarpLimits()): List<WarpPoint> {
        var result = path.map { it.copy() }
        if (result.isEmpty()) return result
        for (w in windows.sortedBy { it.start }) {
            val target = targets[w.name] ?: continue
            val from = sample(result, w.start)
            val end = sample(result, w.end)
            val err = error(w, from, end, target, limits)
            val c = cos(err.yaw)
            val s = sin(err.yaw)
            result = result.map { p ->
                when {
                    p.time <= w.start -> p
                    p.time < w.end -> {
                        val k = progress(w.start, w.end, p.time)
                        WarpPoint(p.time, Vector3f(err.translation).mul(k).add(p.position), p.yaw + err.yaw * k)
                    }
                    else -> {
                        val d = Vector3f(p.position).sub(end.position)
                        val turned = Vector3f(d.x * c + d.z * s, d.y, -d.x * s + d.z * c)
                        WarpPoint(p.time, turned.add(end.position).add(err.translation), p.yaw + err.yaw)
                    }
                }
            }
        }
        return result
    }

    internal fun wrap(a: Float): Float {
        var r = a
        val twoPi = (2.0 * PI).toFloat()
        while (r > PI) r -= twoPi
        while (r < -PI) r += twoPi
        return r
    }
}

/**
 * [from] and [end] are unrolled clip seconds; [error] is in the frame the character had at [origin]. The root lands
 * on the target exactly when the window ends.
 */
class WarpRun(
    val window: WarpWindow,
    val origin: Float,
    val from: Float,
    val end: Float,
    val error: WarpError,
    private val authored: (Float, Float, RootDelta) -> RootDelta,
) {
    private val a = RootDelta()
    private val b = RootDelta()

    /** In the frame at [t0]. */
    fun step(t0: Float, t1: Float, out: RootDelta): RootDelta {
        point(t0, a)
        point(t1, b)
        val d = Vector3f(b.translation).sub(a.translation)
        val c = cos(a.yaw)
        val s = sin(a.yaw)
        out.translation.set(d.x * c - d.z * s, d.y, d.x * s + d.z * c)
        out.yaw = b.yaw - a.yaw
        return out
    }

    /** In the origin frame. */
    fun point(t: Float, out: RootDelta): RootDelta {
        if (t <= origin) return out.clear()
        authored(origin, t, out)
        val k = MotionWarp.progress(from, end, t)
        out.translation.fma(k, error.translation)
        out.yaw += error.yaw * k
        return out
    }
}
