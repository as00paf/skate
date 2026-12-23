package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.lighting.ModelBounds
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Vector3f
import kotlin.math.atan
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/** A world-space bounding sphere. */
data class FrameBounds(val center: Vector3f, val radius: Float)

/** Where the editor camera goes to show a [FrameBounds] whole. */
data class FramePose(val position: Vector3f, val target: Vector3f, val farPlane: Float)

/** Frame All: fits the editor camera to the visible renderables of a scene. */
object ViewportFraming {
    /** The default view on open: from above and to the side, so a long level along one axis is not seen end-on. */
    val DEFAULT_DIRECTION: Vector3f = Vector3f(1f, -0.8f, -1f).normalize()

    /** A sphere this many times larger than all the others together is a backdrop (ground, valley, sky dome). */
    const val BACKDROP_RATIO = 3f

    /** Fraction of the view the bounds fill; the rest is margin. */
    private const val MARGIN = 1.15f

    /** A sphere smaller than this is grown to it, so a single point still gets a usable view. */
    private const val MIN_RADIUS = 0.5f

    /**
     * The union of the world bounding spheres of [scene]'s visible, enabled renderables and texts (a hidden or disabled
     * object hides its children too), backdrops left out ([withoutBackdrops]). [updateWorld] brings a transform's world
     * matrix up to date; it is called parents first. Null when nothing renders.
     */
    fun sceneBounds(scene: Scene, updateWorld: (Transform) -> Unit): FrameBounds? {
        val spheres = ArrayList<FrameBounds>()
        fun walk(go: GameObject) {
            if (!go.isEnabled || !go.isVisible) return
            val transform = go.getComponent<Transform>()
            transform?.let(updateWorld)
            val model = go.getComponent<RenderComponent>()?.takeIf { it.enabled }?.model
            if (model != null && transform != null) {
                val bounds = ModelBounds.of(model)
                if (bounds.radius > 0f) {
                    val center = Vector3f()
                    spheres += FrameBounds(center, bounds.toWorld(transform.worldMatrix, center))
                }
            }
            if (transform != null) WorldTextBounds.labelOf(go)?.let { spheres += WorldTextBounds.sphere(it) }
            go.children.forEach(::walk)
        }
        scene.children.forEach(::walk)
        return union(withoutBackdrops(spheres))
    }

    /**
     * [spheres] without the backdrops: while the largest sphere is more than [BACKDROP_RATIO] times the radius of the
     * union of the rest, it is dropped. A ground plane under a level would otherwise shrink the level to a dot.
     */
    fun withoutBackdrops(spheres: List<FrameBounds>): List<FrameBounds> {
        val kept = spheres.sortedByDescending { it.radius }.toMutableList()
        while (kept.size > 1 && isBackdrop(kept[0], union(kept.subList(1, kept.size))!!)) kept.removeAt(0)
        return kept
    }

    /** The smallest sphere around the box that holds every sphere of [spheres], or null when empty. */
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

    /**
     * Places the camera on the line through the bounds' centre along [direction] (the camera's forward), far enough
     * that the whole sphere fits the narrower of the vertical [fovDegrees] and the horizontal one at [aspect]. The far
     * plane grows to reach the back of the sphere; it never shrinks below [farPlane].
     */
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

    /** The orthographic zoom (world units per pixel) that fits [bounds] in a [width] x [height] pixel viewport. */
    fun orthoZoom(bounds: FrameBounds, width: Int, height: Int): Float =
        2f * max(bounds.radius, MIN_RADIUS) * MARGIN / min(width, height).coerceAtLeast(1)
}
