package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.ecs.components.WheelConfig
import org.joml.Vector3f
import org.joml.Vector3fc
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** How fast and where to a driver of one skill goes along a [DrivingLine]. */
internal object VehicleDriverModel {
    const val GRAVITY = 9.81f

    fun maxThrottle(skill: Float): Float = between(0.6f, 1f, skill)

    /** Metres from the front axle to the rear one. */
    fun wheelbase(wheels: List<WheelConfig>): Float {
        val length = (wheels.maxOfOrNull { it.offset.z } ?: 0f) - (wheels.minOfOrNull { it.offset.z } ?: 0f)
        return length.coerceAtLeast(MIN_WHEELBASE)
    }

    /** Speed in m/s allowed at [distance]: slow enough for the bend there, and to brake for what follows. */
    fun allowedSpeed(line: DrivingLine, distance: Float, speed: Float, grip: Float, skill: Float): Float {
        val cornering = between(0.5f, 0.85f, skill) * grip * GRAVITY
        val braking = between(0.45f, 0.8f, skill) * grip * GRAVITY
        val sight = speed * speed / (2f * braking) + SIGHT_MARGIN
        var allowed = Float.POSITIVE_INFINITY
        var ahead = 0f
        while (ahead <= sight) {
            val bend = abs(line.bendAt(distance + ahead))
            if (bend > STRAIGHT) allowed = min(allowed, cornering / bend + 2f * braking * ahead)
            ahead += SIGHT_STEP
        }
        if (!line.loop) allowed = min(allowed, 2f * braking * (line.length - distance - END_MARGIN).coerceAtLeast(0f))
        return sqrt(allowed)
    }

    /** Point the vehicle steers at: further ahead the faster it goes. */
    fun aim(line: DrivingLine, distance: Float, speed: Float, wheelbase: Float, out: Vector3f): Vector3f =
        line.pointAt(distance + wheelbase * AIM_LENGTHS + speed.coerceAtLeast(0f) * AIM_TIME, out)

    /**
     * Angle of the steering wheels in radians, positive to the left, whose circle leads through [aim]; full lock
     * ([maxAngle]) when it lies behind.
     */
    fun wheelAngle(position: Vector3fc, yaw: Float, aim: Vector3fc, wheelbase: Float, maxAngle: Float): Float {
        val x = aim.x() - position.x()
        val z = aim.z() - position.z()
        val reach = sqrt(x * x + z * z)
        val ahead = sin(yaw) * x + cos(yaw) * z
        val left = cos(yaw) * x - sin(yaw) * z
        return when {
            reach < MIN_REACH -> 0f
            ahead < 0f -> if (left < 0f) -maxAngle else maxAngle
            else -> atan(STEER_GAIN * wheelbase * 2f * left / (reach * reach)).coerceIn(-maxAngle, maxAngle)
        }
    }

    private fun between(low: Float, high: Float, skill: Float): Float = low + (high - low) * skill.coerceIn(0f, 1f)

    private const val STRAIGHT = 1e-4f
    private const val SIGHT_STEP = 2f
    private const val SIGHT_MARGIN = 4f
    private const val END_MARGIN = 1f
    private const val AIM_LENGTHS = 1.6f
    private const val AIM_TIME = 0.35f
    private const val MIN_WHEELBASE = 0.1f
    private const val MIN_REACH = 0.1f

    /** Above 1, because tyres slide a little wide of the circle their angle describes. */
    private const val STEER_GAIN = 1.3f
}
