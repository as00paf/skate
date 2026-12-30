package com.pafoid.skate.templates

import org.joml.Vector2f
import kotlin.math.atan2
import kotlin.math.sqrt

internal class RacingAutopilot(private val car: RacingDrive) {
    private val line = (0 until RacingTrack.length.toInt()).map { RacingTrack.at(it.toFloat()) }
    private val speeds = racingSpeeds()

    fun drive() {
        val position = car.position
        val here = Vector2f(position.x, position.z)
        val nearest = line.indices.minBy { here.distanceSquared(line[it].position.x, line[it].position.z) }
        val speed = car.speed

        val aim = line[(nearest + (AIM_NEAR + speed * AIM_TIME).toInt()) % line.size].position
        val target = Vector2f(aim.x, aim.z).sub(here)
        val forward = car.rotated(0f, 0f, 1f)
        val angle = atan2(forward.z * target.x - forward.x * target.y, forward.x * target.x + forward.z * target.y)
        car.vehicle.steering = (-angle * STEER_GAIN).coerceIn(-1f, 1f)

        val allowed = speeds[(nearest + 1) % line.size]
        car.vehicle.throttle = if (speed < allowed) 1f else 0f
        car.vehicle.brake = ((speed - allowed) * BRAKE_GAIN).coerceIn(0f, 1f)
    }

    private fun racingSpeeds(): FloatArray {
        val speeds = FloatArray(line.size) { minOf(TOP_SPEED, sqrt(CORNER_GRIP * line[it].radius)) }
        repeat(2) {
            for (i in line.indices.reversed()) {
                val next = speeds[(i + 1) % line.size]
                speeds[i] = minOf(speeds[i], sqrt(next * next + 2f * BRAKING))
            }
        }
        return speeds
    }

    private companion object {
        const val TOP_SPEED = 80f
        const val CORNER_GRIP = 8f
        const val BRAKING = 8f
        const val BRAKE_GAIN = 0.5f
        const val AIM_NEAR = 4f
        const val AIM_TIME = 0.35f
        const val STEER_GAIN = 4f
    }
}
