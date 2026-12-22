package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraFov
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

object ShowcaseFraming {

    const val CONTENT_HEIGHT = 2.5f
    const val SCREEN_FILL = 0.9f
    const val LOOK_AT_HEIGHT = 1f

    fun lookAt(footprint: ShowcaseLayout.Footprint) = Vector3f(footprint.centerX, LOOK_AT_HEIGHT, footprint.centerZ)

    fun corners(footprint: ShowcaseLayout.Footprint): List<Vector3f> =
        listOf(footprint.minX, footprint.maxX).flatMap { x ->
            listOf(footprint.minZ, footprint.maxZ).flatMap { z ->
                listOf(Vector3f(x, 0f, z), Vector3f(x, CONTENT_HEIGHT, z))
            }
        }

    fun backDirection(pitchDegrees: Float): Vector3f {
        val pitch = Math.toRadians(pitchDegrees.toDouble())
        return Vector3f(0f, sin(pitch).toFloat(), cos(pitch).toFloat())
    }

    fun distanceToFit(
        footprint: ShowcaseLayout.Footprint,
        pitchDegrees: Float,
        verticalFovDegrees: Float = CameraComponent().fov,
        aspect: Float = CameraFov.DEFAULT_REFERENCE_ASPECT,
    ): Float {
        val back = backDirection(pitchDegrees)
        val up = Vector3f(0f, back.z, -back.y)
        val tanV = tan(Math.toRadians(verticalFovDegrees / 2.0)).toFloat() * SCREEN_FILL
        val tanH = tanV * aspect
        val target = lookAt(footprint)
        var distance = 0f
        for (corner in corners(footprint)) {
            val q = corner.sub(target)
            val towardCamera = q.dot(back)
            distance = maxOf(distance, towardCamera + abs(q.x) / tanH, towardCamera + abs(q.dot(up)) / tanV)
        }
        return distance
    }
}
