package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DrivingPathComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.WorldPose
import com.pafoid.skate.engine.render.lighting.ModelBounds
import com.pafoid.skate.engine.render.renderer.RenderTraversal
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Vector3f
import kotlin.math.atan
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

data class FrameBounds(val center: Vector3f, val radius: Float)

data class FramePose(val position: Vector3f, val target: Vector3f, val farPlane: Float)

object ViewportFraming {
    val DEFAULT_DIRECTION: Vector3f = Vector3f(1f, -0.8f, -1f).normalize()

    const val BACKDROP_RATIO = 3f

    private const val MARGIN = 1.15f

    private const val MIN_RADIUS = 0.5f

    fun sceneBounds(scene: Scene, updateWorld: (Transform) -> Unit): FrameBounds? {
        val spheres = ArrayList<FrameBounds>()
        fun walk(go: GameObject) {
            if (!go.isEnabled || !go.isVisible) return
            val transform = go.getComponent<Transform>()
            transform?.let(updateWorld)
            RenderTraversal.forEachMesh(go) { mesh ->
                val bounds = mesh.model?.let(ModelBounds::of)
                if (transform != null && bounds != null && bounds.radius > 0f) {
                    val center = Vector3f()
                    spheres += FrameBounds(center, bounds.toWorld(transform.worldMatrix, center))
                }
            }
            if (transform != null) WorldTextBounds.labelOf(go)?.let { spheres += WorldTextBounds.sphere(it) }
            pathBounds(go)?.let { spheres += it }
            go.children.forEach(::walk)
        }
        scene.children.forEach(::walk)
        return union(withoutBackdrops(spheres))
    }

    fun pathBounds(go: GameObject): FrameBounds? {
        val path = go.getComponent<DrivingPathComponent>() ?: return null
        return union(go.children.map { FrameBounds(WorldPose.of(it).position, path.halfWidth) })
    }

    fun withoutBackdrops(spheres: List<FrameBounds>): List<FrameBounds> {
        val kept = spheres.sortedByDescending { it.radius }.toMutableList()
        while (true) {
            val rest = union(kept.drop(1)) ?: return kept
            if (!isBackdrop(kept[0], rest)) return kept
            kept.removeAt(0)
        }
    }

    fun union(spheres: List<FrameBounds>): FrameBounds? {
        if (spheres.isEmpty()) return null
        val lo = Vector3f(Float.MAX_VALUE)
        val hi = Vector3f(-Float.MAX_VALUE)
        for (s in spheres) {
            lo.min(Vector3f(s.center).sub(s.radius, s.radius, s.radius))
            hi.max(Vector3f(s.center).add(s.radius, s.radius, s.radius))
        }
        val center = Vector3f(lo).add(hi).mul(0.5f)
        val radius = spheres.maxOf { it.center.distance(center) + it.radius }
        return FrameBounds(center, radius)
    }

    fun pose(bounds: FrameBounds, direction: Vector3f, fovDegrees: Float, aspect: Float, farPlane: Float): FramePose {
        val radius = max(bounds.radius, MIN_RADIUS)
        val halfVertical = (fovDegrees.coerceIn(1f, 179f) * 0.5f).toRadiansF()
        val halfHorizontal = atan(tan(halfVertical) * aspect.coerceAtLeast(0.01f))
        val distance = radius * MARGIN / sin(min(halfVertical, halfHorizontal))
        val forward =
            if (direction.lengthSquared() < 1e-6f) Vector3f(DEFAULT_DIRECTION) else Vector3f(direction).normalize()
        val position = Vector3f(bounds.center).sub(forward.mul(distance))
        return FramePose(position, Vector3f(bounds.center), max(farPlane, (distance + radius) * 1.05f))
    }

    private fun isBackdrop(largest: FrameBounds, rest: FrameBounds) =
        largest.radius > BACKDROP_RATIO * max(rest.radius, MIN_RADIUS)

    fun orthoZoom(bounds: FrameBounds, width: Int, height: Int): Float =
        2f * max(bounds.radius, MIN_RADIUS) * MARGIN / min(width, height).coerceAtLeast(1)
}
