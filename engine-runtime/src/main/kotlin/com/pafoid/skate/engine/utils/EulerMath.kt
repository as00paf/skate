package com.pafoid.skate.engine.utils

import org.joml.Matrix3f
import org.joml.Quaternionf
import org.joml.Quaternionfc
import org.joml.Vector3f
import org.joml.Vector3fc
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.round
import kotlin.math.sqrt

/**
 * Conversions between quaternions and the engine's Euler convention: XYZ degrees, R = Rx·Ry·Rz (the order of
 * `Quaternionf.rotationXYZ`, and of `Transform.rotation`). The middle angle (Y) is the one that locks at ±90°.
 */
object EulerMath {

    private const val GIMBAL_COS = 1e-6f

    /** [out] = the rotation of the Euler XYZ [degrees]. */
    fun quatFromEulerDegrees(degrees: Vector3fc, out: Quaternionf = Quaternionf()): Quaternionf =
        out.rotationXYZ(degrees.x().toRadiansF(), degrees.y().toRadiansF(), degrees.z().toRadiansF())

    /**
     * One Euler XYZ decomposition of [q] in degrees, Y in [-90, 90]. Uses `atan2` for the middle angle, which keeps
     * its precision near ±90° where `asin` does not. At gimbal lock the whole free angle goes into X, Z = 0.
     */
    fun eulerDegrees(q: Quaternionfc, out: Vector3f = Vector3f()): Vector3f {
        val m = Matrix3f().set(q)
        val cosY = sqrt(m.m00 * m.m00 + m.m10 * m.m10)
        val y = atan2(m.m20, cosY)
        if (cosY > GIMBAL_COS) {
            out.set(atan2(-m.m21, m.m22), y, atan2(-m.m10, m.m00))
        } else {
            out.set(atan2(m.m12, m.m11), y, 0f)
        }
        return out.mul(RAD_TO_DEG)
    }

    /**
     * The Euler XYZ degrees of [q] closest to [hint], so a value shown to the user moves continuously: each angle
     * lies within ±180° of the hint's, and of the two XYZ solutions `(x, y, z)` and `(x+180, 180−y, z+180)` the one
     * with the smaller total change wins. At gimbal lock (Y = ±90°, where the rotation depends only on x + z at +90°
     * and x − z at −90°) Z keeps the hint's value and X takes the free angle.
     * [out] may be [hint].
     */
    fun closestEulerDegrees(q: Quaternionfc, hint: Vector3fc, out: Vector3f = Vector3f()): Vector3f {
        val hx = hint.x()
        val hy = hint.y()
        val hz = hint.z()
        val m = Matrix3f().set(q)
        val cosY = sqrt(m.m00 * m.m00 + m.m10 * m.m10)
        val y = atan2(m.m20, cosY) * RAD_TO_DEG
        if (cosY <= GIMBAL_COS) {
            val free = atan2(m.m12, m.m11) * RAD_TO_DEG
            val x = if (y > 0f) free - hz else free + hz
            return out.set(near(x, hx), near(y, hy), hz)
        }
        val x = atan2(-m.m21, m.m22) * RAD_TO_DEG
        val z = atan2(-m.m10, m.m00) * RAD_TO_DEG
        val ax = near(x, hx)
        val ay = near(y, hy)
        val az = near(z, hz)
        val bx = near(x + 180f, hx)
        val by = near(180f - y, hy)
        val bz = near(z + 180f, hz)
        val costA = abs(ax - hx) + abs(ay - hy) + abs(az - hz)
        val costB = abs(bx - hx) + abs(by - hy) + abs(bz - hz)
        return if (costB < costA) out.set(bx, by, bz) else out.set(ax, ay, az)
    }

    private fun near(angle: Float, reference: Float): Float {
        if (!reference.isFinite()) return angle
        return angle + 360f * round((reference - angle) / 360f)
    }

    private const val RAD_TO_DEG = (180.0 / Math.PI).toFloat()
}
