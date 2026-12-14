package com.pafoid.skate.engine.animation.edit

import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.round

/** XYZ order, degrees. */
class EulerCurves(val times: FloatArray, val x: FloatArray, val y: FloatArray, val z: FloatArray) {
    val size: Int get() = times.size

    fun at(i: Int) = Vector3f(x[i], y[i], z[i])

    fun withKey(i: Int, deg: Vector3f): EulerCurves =
        EulerCurves(times, x.copyOf().also { it[i] = deg.x }, y.copyOf().also { it[i] = deg.y }, z.copyOf().also { it[i] = deg.z })

    /** Stored (FREE, BROKEN) tangents drop to AUTO: quaternion tangents cannot be derived from Euler handles. */
    fun toTrack(track: SkTrack): SkTrack {
        require(track.path == AnimationPath.ROTATION) { "Euler curves need a rotation track" }
        val rows = Array(size) { QuatMath.toRow(eulerDegToQuat(at(it))) }
        QuatMath.makeContinuous(rows)
        val keys = List(size) { i ->
            val mode = track.keys.getOrNull(i)?.tangentMode?.takeIf { !it.stored } ?: TangentMode.AUTO
            SkKey(times[i], rows[i].toList(), mode)
        }
        return track.copy(keys = keys)
    }
}

/**
 * Unwrapped so the curves are continuous: each key picks, among the equivalent Euler triples (±360° per axis and the
 * (x+180, 180-y, z+180) twin), the one closest to the previous key.
 */
fun SkTrack.toEulerCurves(): EulerCurves {
    require(path == AnimationPath.ROTATION) { "Euler curves need a rotation track" }
    val n = keys.size
    val xs = FloatArray(n); val ys = FloatArray(n); val zs = FloatArray(n)
    var prev: Vector3f? = null
    val q = Quaternionf()
    for (i in 0 until n) {
        QuatMath.toQuat(keys[i].value.toFloatArray(), q).normalize()
        val e = quatToEulerDeg(q)
        val picked = prev?.let { closest(e, it) } ?: simplest(e)
        xs[i] = picked.x; ys[i] = picked.y; zs[i] = picked.z
        prev = picked
    }
    return EulerCurves(times, xs, ys, zs)
}

/** Same order as `Quaternionf.rotationXYZ`. */
fun eulerDegToQuat(deg: Vector3f, out: Quaternionf = Quaternionf()): Quaternionf =
    out.rotationXYZ(Math.toRadians(deg.x.toDouble()).toFloat(), Math.toRadians(deg.y.toDouble()).toFloat(), Math.toRadians(deg.z.toDouble()).toFloat())

fun quatToEulerDeg(q: Quaternionf): Vector3f {
    val r = q.getEulerAnglesXYZ(Vector3f())
    return Vector3f(Math.toDegrees(r.x.toDouble()).toFloat(), Math.toDegrees(r.y.toDouble()).toFloat(), Math.toDegrees(r.z.toDouble()).toFloat())
}

private fun closest(e: Vector3f, prev: Vector3f): Vector3f {
    val a = unwrap(e, prev)
    val b = unwrap(Vector3f(e.x + 180f, 180f - e.y, e.z + 180f), prev)
    return if (a.distanceSquared(prev) <= b.distanceSquared(prev)) a else b
}

/** Yaw 150 reads (0, 150, 0), not (180, 30, 180). */
private fun simplest(e: Vector3f): Vector3f {
    val twin = Vector3f(e.x + 180f, 180f - e.y, e.z + 180f)
    val a = unwrap(e, Vector3f()); val b = unwrap(twin, Vector3f())
    return if (magnitude(a) <= magnitude(b)) a else b
}

private fun magnitude(v: Vector3f) = abs(v.x) + abs(v.y) + abs(v.z)

private fun unwrap(e: Vector3f, prev: Vector3f) = Vector3f(near(e.x, prev.x), near(e.y, prev.y), near(e.z, prev.z))

private fun near(angle: Float, ref: Float) = angle + 360f * round((ref - angle) / 360f)
