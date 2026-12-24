package com.pafoid.skate.templates

import org.joml.Vector2f
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal class RacingAutopilot(private val car: RacingDrive) {
    private class LinePoint(val point: Vector2f, val corner: Boolean)

    private val line = racingLine()

    fun drive() {
        val position = car.position
        val here = Vector2f(position.x, position.z)
        val nearest = line.indices.minBy { line[it].point.distanceSquared(here) }
        val speed = car.speed

        val target = Vector2f(at(nearest + (AIM_NEAR + speed * AIM_TIME).toInt()).point).sub(here)
        val forward = car.rotated(0f, 0f, 1f)
        val angle = atan2(forward.z * target.x - forward.x * target.y, forward.x * target.x + forward.z * target.y)
        car.vehicle.steering = (-angle * STEER_GAIN).coerceIn(-1f, 1f)

        val corner = (0..BRAKE_VIEW).firstOrNull { at(nearest + it).corner }
        val allowed = if (corner == null) Float.MAX_VALUE else sqrt(CORNER_SPEED * CORNER_SPEED + 2f * BRAKING * corner)
        car.vehicle.throttle = if (speed < allowed) 1f else 0f
        car.vehicle.brake = ((speed - allowed) * BRAKE_GAIN).coerceIn(0f, 1f)
    }

    private fun at(index: Int) = line[index % line.size]

    private fun racingLine(): List<LinePoint> {
        val x = RacingTemplate.CENTER_HALF_X - RADIUS
        val z = RacingTemplate.CENTER_HALF_Z - RADIUS
        val centers = listOf(Vector2f(x, z), Vector2f(-x, z), Vector2f(-x, -z), Vector2f(x, -z))
        val quarter = PI.toFloat() / 2f
        val arcSteps = (RADIUS * quarter).toInt()
        return centers.flatMapIndexed { i, center ->
            val arc = (0..arcSteps).map { step ->
                val turn = (i + step.toFloat() / arcSteps) * quarter
                LinePoint(Vector2f(cos(turn), sin(turn)).mul(RADIUS).add(center), corner = true)
            }
            val exit = arc.last().point
            val next = (i + 1) * quarter
            val along = Vector2f(-sin(next), cos(next))
            val length = center.distance(centers[(i + 1) % centers.size]).toInt()
            arc + (1 until length).map { LinePoint(Vector2f(along).mul(it.toFloat()).add(exit), corner = false) }
        }
    }

    private companion object {
        const val RADIUS = 14f
        const val CORNER_SPEED = 11f
        const val BRAKING = 7f
        const val BRAKE_VIEW = 60
        const val BRAKE_GAIN = 0.5f
        const val AIM_NEAR = 4f
        const val AIM_TIME = 0.35f
        const val STEER_GAIN = 4f
    }
}
