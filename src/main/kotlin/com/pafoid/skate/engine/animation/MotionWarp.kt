package com.pafoid.skate.engine.animation

import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * A clip's warp window (ANI-47, ANI-33 §4.2), in clip seconds: inside it the root motion is bent so that the root at
 * [end] lands on the warp target named [name] (set by gameplay, `Animator.setWarpTarget`). Only the chosen axes bend.
 */
data class WarpWindow(
    val name: String,
    val start: Float,
    val end: Float,
    val horizontal: Boolean = true,
    val vertical: Boolean = false,
    val yaw: Boolean = true,
)

/**
 * How far a warp may bend a clip: the position error at most [stretch] times the window's authored movement (at least
 * [minDistance] metres of it), and the turn at most [maxYawDegrees]. A target further away is reached only up to the
 * limit, and the warp reports it ([WarpError.clamped]) so gameplay can refuse the move instead.
 */
data class WarpLimits(val stretch: Float = 0.3f, val maxYawDegrees: Float = 45f, val minDistance: Float = 0.25f)

/** A point of a root path: [position] in metres and [yaw] in radians about +Y, at [time] seconds. */
data class WarpPoint(val time: Float, val position: Vector3f, val yaw: Float = 0f) {
    fun copy(): WarpPoint = WarpPoint(time, Vector3f(position), yaw)
}

/** The correction a warp spreads over its window, and whether [WarpLimits] cut it short. */
data class WarpError(val translation: Vector3f, val yaw: Float, val clamped: Boolean)

/** Pure motion warping maths (ANI-47). */
object MotionWarp {
    /** Smoothstep easing of the correction over the window. */
    fun ease(u: Float): Float {
        val x = u.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    /** Share of the correction applied at [time] of a window warped from [from] to [end]. */
    fun progress(from: Float, end: Float, time: Float): Float = if (end <= from) (if (time >= end) 1f else 0f) else ease((time - from) / (end - from))

    /**
     * The correction that moves [authoredEnd] (where the root would be at the window's end) onto [target], on
     * [window]'s axes, within [limits]. [authoredFrom] is where the root is when the warp starts (for the authored
     * distance the limit scales with).
     */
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

    /** [path] (sorted by time) at [time], linearly interpolated and held at its ends. */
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
     * Path in, path out: each window with a target in [targets] (in start order, so chained windows start where the
     * previous one landed) bends [path] so that its end lands on the target. Inside the window the correction eases in
     * (smoothstep); after it, the rest of the path is carried along: moved by the error and turned by the yaw error
     * about the landing point. A window without a target leaves the path as it is.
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
 * One warp in progress at runtime (ANI-47): a window instance from [from] to [end] (unrolled clip seconds), its
 * correction [error] in the frame the character had at [origin], and the authored path [authored] from [origin]
 * (`(origin, t)` → movement in that frame). [step] gives the warped movement of a frame, so the root lands on the
 * target exactly when the window ends.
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

    /** The warped movement from [t0] to [t1] (both inside [origin], [end]) into [out], in the frame at [t0]. */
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

    /** Warped position and yaw at [t], in the origin frame. */
    fun point(t: Float, out: RootDelta): RootDelta {
        if (t <= origin) return out.clear()
        authored(origin, t, out)
        val k = MotionWarp.progress(from, end, t)
        out.translation.fma(k, error.translation)
        out.yaw += error.yaw * k
        return out
    }
}
