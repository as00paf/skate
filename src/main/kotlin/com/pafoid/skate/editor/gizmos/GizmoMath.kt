package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.utils.UNIT_X
import com.pafoid.skate.engine.utils.UNIT_Z
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Matrix4f
import org.joml.Quaternionfc
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.round
import kotlin.math.tan

object GizmoMath {
    fun screenSpaceScale(distance: Float, fovRadians: Float, screenFraction: Float = 0.15f): Float =
        2f * distance.coerceAtLeast(0.001f) * tan(fovRadians / 2f) * screenFraction

    fun gizmoSize(
        orthographic: Boolean, distance: Float, fovDegrees: Float, zoom: Float, viewportHeight: Int,
        screenFraction: Float = 0.15f,
    ): Float =
        if (orthographic) {
            viewportHeight * zoom * screenFraction
        } else {
            screenSpaceScale(distance, Math.toRadians((fovDegrees * zoom).toDouble()).toFloat(), screenFraction)
        }

    fun gizmoSize(camera: CameraComponent, distance: Float, screenFraction: Float = 0.15f): Float =
        if (camera.isOrthographic) {
            2f * camera.orthoHalfHeight * screenFraction
        } else {
            screenSpaceScale(distance, camera.verticalFovRadians, screenFraction)
        }

    fun facingViewer(axes: Array<Vector3f>, viewDir: Vector3f): Array<Vector3f> =
        Array(axes.size) { i -> if (axes[i].dot(viewDir) > 0f) Vector3f(axes[i]).negate() else Vector3f(axes[i]) }

    fun toParentSpace(delta: Vector3f, parentWorld: Matrix4f?): Vector3f {
        if (parentWorld == null) return Vector3f(delta)
        return Matrix4f(parentWorld).invert().transformDirection(Vector3f(delta))
    }

    fun pivotOf(transforms: List<Transform>): Vector3f =
        pivot(transforms.map { it.worldMatrix.getTranslation(Vector3f()) })

    fun worldAxes(): Array<Vector3f> = arrayOf(Vector3f(UNIT_X), Vector3f(WORLD_UP), Vector3f(UNIT_Z))

    fun axes(orientation: Quaternionfc, local: Boolean): Array<Vector3f> =
        worldAxes().also { axes -> if (local) axes.forEach { orientation.transform(it).normalize() } }

    fun closestAxisParam(rayOrigin: Vector3f, rayDir: Vector3f, axisOrigin: Vector3f, axisDir: Vector3f): Float? {
        val w = Vector3f(axisOrigin).sub(rayOrigin)
        val b = axisDir.dot(rayDir)
        val denom = 1f - b * b
        if (denom < 1e-4f) return null
        val d = axisDir.dot(w)
        val e = rayDir.dot(w)
        return (b * e - d) / denom
    }

    fun rayToSegmentDistance(rayOrigin: Vector3f, rayDir: Vector3f, a: Vector3f, b: Vector3f): Float {
        val seg = Vector3f(b).sub(a)
        val len = seg.length()
        if (len < 1e-6f) return pointToRay(rayOrigin, rayDir, a)
        val dir = Vector3f(seg).div(len)
        val t = closestAxisParam(rayOrigin, rayDir, a, dir)?.coerceIn(0f, len) ?: 0f
        return pointToRay(rayOrigin, rayDir, Vector3f(a).add(Vector3f(dir).mul(t)))
    }

    private fun pointToRay(origin: Vector3f, dir: Vector3f, p: Vector3f): Float {
        val v = Vector3f(p).sub(origin)
        val t = v.dot(dir).coerceAtLeast(0f)
        return Vector3f(origin).add(Vector3f(dir).mul(t)).distance(p)
    }

    fun pickAxis(
        rayOrigin: Vector3f, rayDir: Vector3f, origin: Vector3f,
        axes: Array<Vector3f>, length: Float, threshold: Float,
    ): Int {
        var best = -1
        var bestDist = threshold
        axes.forEachIndexed { i, axis ->
            val end = Vector3f(origin).add(Vector3f(axis).mul(length))
            val d = rayToSegmentDistance(rayOrigin, rayDir, origin, end)
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return best
    }

    fun snap(value: Float, step: Float): Float = if (step <= 0f) value else round(value / step) * step

    fun rayPlaneHit(rayOrigin: Vector3f, rayDir: Vector3f, planePoint: Vector3f, normal: Vector3f): Vector3f? {
        val denom = normal.dot(rayDir)
        if (abs(denom) < 1e-5f) return null
        val t = Vector3f(planePoint).sub(rayOrigin).dot(normal) / denom
        if (t < 0f) return null
        return Vector3f(rayOrigin).add(Vector3f(rayDir).mul(t))
    }

    fun distanceToCircle(rayOrigin: Vector3f, rayDir: Vector3f, center: Vector3f, normal: Vector3f, radius: Float): Float {
        val hit = rayPlaneHit(rayOrigin, rayDir, center, normal) ?: return Float.MAX_VALUE
        return abs(hit.distance(center) - radius)
    }

    fun pickRing(
        rayOrigin: Vector3f, rayDir: Vector3f, center: Vector3f,
        axes: Array<Vector3f>, radius: Float, threshold: Float,
    ): Int {
        var best = -1
        var bestDist = threshold
        axes.forEachIndexed { i, axis ->
            val d = distanceToCircle(rayOrigin, rayDir, center, axis, radius)
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return best
    }

    fun signedAngle(from: Vector3f, to: Vector3f, axis: Vector3f): Float =
        atan2(axis.dot(Vector3f(from).cross(to)), from.dot(to))

    fun pickPlane(rayOrigin: Vector3f, rayDir: Vector3f, origin: Vector3f, axes: Array<Vector3f>, size: Float): Int {
        var best = -1
        var bestT = Float.MAX_VALUE
        for (i in 0..2) {
            val hit = rayPlaneHit(rayOrigin, rayDir, origin, axes[i]) ?: continue
            val rel = Vector3f(hit).sub(origin)
            val u = rel.dot(axes[(i + 1) % 3]) / size
            val v = rel.dot(axes[(i + 2) % 3]) / size
            if (u in PLANE_MIN..PLANE_MAX && v in PLANE_MIN..PLANE_MAX) {
                val t = hit.distance(rayOrigin)
                if (t < bestT) {
                    bestT = t
                    best = i
                }
            }
        }
        return best
    }

    fun pickCentre(rayOrigin: Vector3f, rayDir: Vector3f, center: Vector3f, radius: Float): Boolean {
        val t = Vector3f(center).sub(rayOrigin).dot(rayDir)
        if (t < 0f) return false
        return Vector3f(rayDir).mul(t).add(rayOrigin).distance(center) <= radius
    }

    const val PLANE_MIN = 0.2f
    const val PLANE_MAX = 0.5f

    fun pivot(points: List<Vector3f>): Vector3f {
        val c = Vector3f()
        if (points.isEmpty()) return c
        points.forEach { c.add(it) }
        return c.div(points.size.toFloat())
    }
}
