package com.pafoid.skate.engine.utils

import org.joml.Quaternionf
import org.joml.Vector3f

object Interpolator {

    fun linear(start: Vector3f, end: Vector3f, t: Float, dest: Vector3f): Vector3f {
        return start.lerp(end, t, dest)
    }

    fun slerp(start: Quaternionf, end: Quaternionf, t: Float, dest: Quaternionf): Quaternionf {
        return start.slerp(end, t, dest)
    }

    fun lerp(start: Float, end: Float, t: Float): Float {
        return start + (end - start) * t
    }

    /** glTF 2.0 CUBIC_SPLINE (Hermite); [deltaTime] between keyframes scales the tangents. */
    fun cubicSpline(
        p0: Float, m0: Float,
        p1: Float, m1: Float,
        t: Float,
        deltaTime: Float
    ): Float {
        val t2 = t * t
        val t3 = t2 * t
        
        val h00 = 2 * t3 - 3 * t2 + 1
        val h10 = t3 - 2 * t2 + t
        val h01 = -2 * t3 + 3 * t2
        val h11 = t3 - t2

        return h00 * p0 + h10 * deltaTime * m0 + h01 * p1 + h11 * deltaTime * m1
    }

    fun step(start: Vector3f, t: Float, dest: Vector3f): Vector3f {
        return dest.set(start)
    }

    fun step(start: Quaternionf, t: Float, dest: Quaternionf): Quaternionf {
        return dest.set(start)
    }

    /** glTF 2.0 CUBIC_SPLINE (Hermite); [deltaTime] between keyframes scales the tangents. */
    fun cubicSpline(
        p0: Vector3f, m0: Vector3f,
        p1: Vector3f, m1: Vector3f,
        t: Float,
        deltaTime: Float,
        dest: Vector3f
    ): Vector3f {
        val t2 = t * t
        val t3 = t2 * t
        
        val h00 = 2 * t3 - 3 * t2 + 1
        val h10 = t3 - 2 * t2 + t
        val h01 = -2 * t3 + 3 * t2
        val h11 = t3 - t2

        dest.x = h00 * p0.x + h10 * deltaTime * m0.x + h01 * p1.x + h11 * deltaTime * m1.x
        dest.y = h00 * p0.y + h10 * deltaTime * m0.y + h01 * p1.y + h11 * deltaTime * m1.y
        dest.z = h00 * p0.z + h10 * deltaTime * m0.z + h01 * p1.z + h11 * deltaTime * m1.z
        
        return dest
    }

    fun cubicSpline(
        p0: Quaternionf, m0: Quaternionf,
        p1: Quaternionf, m1: Quaternionf,
        t: Float,
        deltaTime: Float,
        dest: Quaternionf
    ): Quaternionf {
        val t2 = t * t
        val t3 = t2 * t
        
        val h00 = 2 * t3 - 3 * t2 + 1
        val h10 = t3 - 2 * t2 + t
        val h01 = -2 * t3 + 3 * t2
        val h11 = t3 - t2

        // The Hermite blend of the components, then normalized (an NLERP-style approximation).
        
        dest.set(
            h00 * p0.x + h10 * deltaTime * m0.x + h01 * p1.x + h11 * deltaTime * m1.x,
            h00 * p0.y + h10 * deltaTime * m0.y + h01 * p1.y + h11 * deltaTime * m1.y,
            h00 * p0.z + h10 * deltaTime * m0.z + h01 * p1.z + h11 * deltaTime * m1.z,
            h00 * p0.w + h10 * deltaTime * m0.w + h01 * p1.w + h11 * deltaTime * m1.w
        )
        dest.normalize()
        
        return dest
    }

    fun lerpAngle(current: Float, target: Float, t: Float): Float {
        var delta = target - current

        while (delta > Math.PI) delta -= (2 * Math.PI).toFloat()
        while (delta < -Math.PI) delta += (2 * Math.PI).toFloat()

        return current + delta * t
    }
}
