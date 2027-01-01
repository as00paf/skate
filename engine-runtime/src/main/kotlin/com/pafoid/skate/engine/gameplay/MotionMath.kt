package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.utils.EulerMath
import org.joml.Quaternionfc
import org.joml.Vector2f
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

object MotionMath {

    private const val DEG_TO_RAD = (PI / 180.0).toFloat()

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
    fun flatLength(v: Vector3f): Float = hypot(v.x, v.z)

    fun yawOfDirection(direction: Vector3f): Float = atan2(direction.x, direction.z)

    fun directionOfYaw(yaw: Float, dest: Vector3f = Vector3f()): Vector3f =
        dest.set(sin(yaw), 0f, cos(yaw))

    /** 0 = +Z. */
    fun yawOfRotation(q: Quaternionfc): Float =
        atan2(2f * (q.w() * q.y() + q.x() * q.z()), 1f - 2f * (q.y() * q.y() + q.z() * q.z()))

    /** [EulerMath.eulerDegrees] in radians. Retired: delete once its last callers use `setOrientation`. */
    fun eulerXYZ(q: Quaternionfc, dest: Vector3f = Vector3f()): Vector3f =
        EulerMath.eulerDegrees(q, dest).mul(DEG_TO_RAD)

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
