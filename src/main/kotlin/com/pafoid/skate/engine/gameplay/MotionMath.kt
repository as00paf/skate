package com.pafoid.skate.engine.gameplay

import org.joml.Quaternionf
import org.joml.Vector2f
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

object MotionMath {

    fun approach(current: Float, target: Float, maxDelta: Float): Float = when {
        current < target -> min(current + maxDelta, target)
        else -> maxOf(current - maxDelta, target)
    }

    /** Zero when degenerate. */
    fun cameraRelativeDirection(forward: Vector3f, right: Vector3f, input: Vector2f, dest: Vector3f = Vector3f()): Vector3f {
        dest.set(forward).mul(input.y).fma(input.x, right)
        dest.y = 0f
        val len = dest.length()
        if (len.isNaN() || len < 1e-5f) return dest.zero()
        return dest.div(len)
    }

    /** 0 = +Z. */
    fun yawOfDirection(direction: Vector3f): Float = atan2(direction.x, direction.z)

    fun directionOfYaw(yaw: Float, dest: Vector3f = Vector3f()): Vector3f =
        dest.set(sin(yaw), 0f, cos(yaw))

    /** 0 = +Z. */
    fun yawOfRotation(q: Quaternionf): Float =
        atan2(2f * (q.w * q.y + q.x * q.z), 1f - 2f * (q.y * q.y + q.z * q.z))

    /** Stable at the ±90° middle angle where JOML's `getEulerAnglesXYZ` loses the outer angles (a board heading 90° mid-flip). */
    fun eulerXYZ(q: Quaternionf, dest: Vector3f = Vector3f()): Vector3f {
        val m = org.joml.Matrix3f().set(q)
        // JOML names fields column first: m20 is column 2, row 0 (sin of the middle angle for Rx·Ry·Rz).
        // cos of the middle angle from the other terms of its row: atan2 keeps precision where asin(≈1) does not.
        val cosY = sqrt(m.m00 * m.m00 + m.m10 * m.m10)
        val y = atan2(m.m20, cosY)
        return if (cosY > 1e-6f) {
            dest.set(atan2(-m.m21, m.m22), y, atan2(-m.m10, m.m00))
        } else {
            // Gimbal lock: only x ± z is defined; put it all in x.
            dest.set(atan2(m.m12, m.m11), y, 0f)
        }
    }

    fun wrapAngle(angle: Float): Float {
        var a = angle
        val twoPi = (2 * PI).toFloat()
        while (a > PI) a -= twoPi
        while (a <= -PI) a += twoPi
        return a
    }

    fun smoothAngle(current: Float, target: Float, rate: Float, dt: Float): Float {
        val t = (rate * dt).coerceIn(0f, 1f)
        return current + wrapAngle(target - current) * t
    }

    fun lerpClamped(x: Float, minX: Float, maxX: Float, minY: Float, maxY: Float): Float {
        if (maxX <= minX) return maxY
        val t = ((x - minX) / (maxX - minX)).coerceIn(0f, 1f)
        return minY + (maxY - minY) * t
    }
}
