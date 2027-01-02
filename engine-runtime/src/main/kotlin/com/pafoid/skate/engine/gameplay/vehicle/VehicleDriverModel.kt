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

private const val GRAVITY = 9.81f

/** What a driver of [skill] asks of tyres with [grip], in g. */
internal class DriverLimits(grip: Float, private val skill: Float) {
    /** Accelerations in m/s². */
    val cornering: Float = between(0.5f, 0.85f) * grip * GRAVITY
    val braking: Float = between(0.45f, 0.8f) * grip * GRAVITY

    val maxThrottle: Float = between(0.6f, 1f)

    /** Seconds kept to the vehicle ahead. */
    val timeGap: Float = between(1.2f, 0.5f)

    private fun between(low: Float, high: Float): Float = low + (high - low) * skill.coerceIn(0f, 1f)
}

/** How fast and where to a driver goes along a [DrivingLine]. */
internal object VehicleDriverModel {
    /** Metres from the front axle to the rear one. */
    fun wheelbase(wheels: List<WheelConfig>): Float {
        val length = (wheels.maxOfOrNull { it.offset.z } ?: 0f) - (wheels.minOfOrNull { it.offset.z } ?: 0f)
        return length.coerceAtLeast(MIN_WHEELBASE)
    }

    /** Height of the vehicle's origin over level ground with its springs out. */
    fun rideHeight(wheels: List<WheelConfig>): Float =
        wheels.maxOfOrNull { it.radius + it.suspensionMaxLength - it.offset.y } ?: 0f

    /**
     * Speed in m/s allowed at [distance], [side] metres to the left of the line: slow enough for the bend there, and to
     * brake for what follows.
     */
    fun allowedSpeed(line: DrivingLine, distance: Float, side: Float, speed: Float, driver: DriverLimits): Float {
        val cornering = driver.cornering
        val braking = driver.braking
        val sight = speed * speed / (2f * braking) + SIGHT_MARGIN
        var allowed = Float.POSITIVE_INFINITY
        var ahead = 0f
        while (ahead <= sight) {
            val bend = bendBeside(line.bendAt(distance + ahead), side)
            if (bend > STRAIGHT) allowed = min(allowed, cornering / bend + 2f * braking * ahead)
            ahead += SIGHT_STEP
        }
        if (!line.loop) allowed = min(allowed, 2f * braking * (line.length - distance - END_MARGIN).coerceAtLeast(0f))
        return sqrt(allowed)
    }

    /** Whether the line bends tighter than [TIGHT_RADIUS] before a vehicle braking now would stand. */
    fun tightBendAhead(line: DrivingLine, distance: Float, speed: Float, braking: Float): Boolean {
        val sight = speed * speed / (2f * braking) + TIGHT_MARGIN
        return generateSequence(0f) { it + SIGHT_STEP }.takeWhile { it <= sight }
            .any { abs(line.bendAt(distance + it)) > 1f / TIGHT_RADIUS }
    }

    /** Point the vehicle steers at, [side] metres to the left of the line: further ahead the faster it goes. */
    fun aim(line: DrivingLine, distance: Float, side: Float, speed: Float, wheelbase: Float): Vector3f =
        line.pointBeside(distance + wheelbase * AIM_LENGTHS + speed.coerceAtLeast(0f) * AIM_TIME, side)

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

    /** One over the radius [side] metres to the left of a line that bends by [bend]. */
    private fun bendBeside(bend: Float, side: Float): Float = abs(bend) / (1f - bend * side).coerceAtLeast(MIN_INSIDE)

    private const val TIGHT_RADIUS = 25f
    private const val TIGHT_MARGIN = 15f
    private const val MIN_INSIDE = 0.2f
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
