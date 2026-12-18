package com.pafoid.skate.editor.commands.scene.placement

import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.lighting.ModelBounds
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * What is under a point of [scene]: a ray straight down against the triangles of every visible renderable and every
 * box collider, the objects in [exclude] (and their children) left out. Built once per placement action, so the
 * world matrices are read once.
 */
class SurfaceProbe(scene: Scene, exclude: Collection<GameObject> = emptyList()) {

    private sealed class Surface(val inverse: Matrix4f, val center: Vector3f, val radius: Float)
    private class MeshSurface(inverse: Matrix4f, center: Vector3f, radius: Float, val parts: List<MeshPart>) :
        Surface(inverse, center, radius)

    private class BoxSurface(inverse: Matrix4f, center: Vector3f, radius: Float, val min: Vector3f, val max: Vector3f) :
        Surface(inverse, center, radius)

    private val surfaces: List<Surface>

    init {
        val skip = exclude.toHashSet()
        val found = ArrayList<Surface>()
        fun walk(go: GameObject) {
            if (go in skip || !go.isEnabled || !go.isVisible) return
            val world = PlacementSpace.world(go)
            val inverse = Matrix4f(world).invert()
            go.getComponent<RenderComponent>()?.takeIf { it.enabled }?.model?.let { model ->
                val bounds = ModelBounds.of(model)
                if (bounds.radius > 0f) {
                    val c = Vector3f()
                    val r = bounds.toWorld(world, c)
                    found += MeshSurface(inverse, c, r, model.mesh)
                }
            }
            PlacementSpace.boxes(go).forEach { (lo, hi) ->
                val localCenter = Vector3f(lo).add(hi).mul(0.5f)
                val c = world.transformPosition(Vector3f(localCenter))
                val r = ModelBounds(localCenter, Vector3f(hi).sub(lo).length() * 0.5f).toWorld(world, Vector3f())
                found += BoxSurface(inverse, c, r, lo, hi)
            }
            go.children.forEach(::walk)
        }
        scene.children.forEach(::walk)
        surfaces = found
    }

    /** The world Y of the first surface straight below ([x], [y], [z]) within [maxDistance], or null. */
    fun below(x: Float, y: Float, z: Float, maxDistance: Float = MAX_DISTANCE): Float? {
        var best = maxDistance
        var hit = false
        val origin = Vector3f()
        val dir = Vector3f()
        for (s in surfaces) {
            val dx = s.center.x - x
            val dz = s.center.z - z
            if (dx * dx + dz * dz > s.radius * s.radius || s.center.y - s.radius > y) continue
            s.inverse.transformPosition(x, y, z, origin)
            s.inverse.transformDirection(0f, -1f, 0f, dir)
            val t = when (s) {
                is MeshSurface -> s.parts.minOfOrNull { rayMesh(origin, dir, it) } ?: NO_HIT
                is BoxSurface -> rayBox(origin, dir, s.min, s.max)
            }
            if (t in 0f..best) {
                best = t
                hit = true
            }
        }
        return if (hit) y - best else null
    }

    companion object {
        const val MAX_DISTANCE = 10_000f
        private const val NO_HIT = Float.MAX_VALUE
        private const val EPSILON = 1e-7f

        /** The nearest t >= 0 where [o] + t[d] crosses a triangle of [part] (both faces), or [NO_HIT]. */
        internal fun rayMesh(o: Vector3f, d: Vector3f, part: MeshPart): Float {
            val v = part.vertices
            val idx = part.indices
            val count = if (idx.isNotEmpty()) idx.size / 3 else v.size / 9
            var best = NO_HIT
            for (tri in 0 until count) {
                val a = if (idx.isNotEmpty()) idx[tri * 3] else tri * 3
                val b = if (idx.isNotEmpty()) idx[tri * 3 + 1] else tri * 3 + 1
                val c = if (idx.isNotEmpty()) idx[tri * 3 + 2] else tri * 3 + 2
                val t = rayTriangle(o, d, v, a * 3, b * 3, c * 3)
                if (t < best) best = t
            }
            return best
        }

        /** Möller–Trumbore on the vertices at offsets [a], [b], [c] of [v]; [NO_HIT] when it misses or is behind. */
        @Suppress("LongParameterList")
        internal fun rayTriangle(o: Vector3f, d: Vector3f, v: FloatArray, a: Int, b: Int, c: Int): Float {
            if (maxOf(a, b, c) + 2 >= v.size) return NO_HIT
            val e1x = v[b] - v[a]; val e1y = v[b + 1] - v[a + 1]; val e1z = v[b + 2] - v[a + 2]
            val e2x = v[c] - v[a]; val e2y = v[c + 1] - v[a + 1]; val e2z = v[c + 2] - v[a + 2]
            val px = d.y * e2z - d.z * e2y; val py = d.z * e2x - d.x * e2z; val pz = d.x * e2y - d.y * e2x
            val det = e1x * px + e1y * py + e1z * pz
            // Parallel to the triangle: no hit (NaN and infinities fail the range checks below).
            val inv = if (abs(det) < EPSILON) Float.NaN else 1f / det
            val tx = o.x - v[a]; val ty = o.y - v[a + 1]; val tz = o.z - v[a + 2]
            val u = (tx * px + ty * py + tz * pz) * inv
            val qx = ty * e1z - tz * e1y; val qy = tz * e1x - tx * e1z; val qz = tx * e1y - ty * e1x
            val w = (d.x * qx + d.y * qy + d.z * qz) * inv
            val t = (e2x * qx + e2y * qy + e2z * qz) * inv
            val inside = u >= 0f && u <= 1f && w >= 0f && u + w <= 1f
            return if (inside && t >= 0f) t else NO_HIT
        }

        /** Slab test: the entry t >= 0 of [o] + t[d] into the box, or [NO_HIT]. A ray starting inside hits at 0. */
        internal fun rayBox(o: Vector3f, d: Vector3f, lo: Vector3f, hi: Vector3f): Float {
            var near = -Float.MAX_VALUE
            var far = Float.MAX_VALUE
            for (axis in 0 until 3) {
                val oa = o[axis]; val da = d[axis]; val l = lo[axis]; val h = hi[axis]
                if (abs(da) < EPSILON) {
                    // Parallel to this slab: inside it, or no hit at all.
                    if (oa < l || oa > h) far = -1f
                } else {
                    val t1 = (l - oa) / da
                    val t2 = (h - oa) / da
                    near = max(near, min(t1, t2))
                    far = min(far, max(t1, t2))
                }
            }
            return if (near > far || far < 0f) NO_HIT else max(near, 0f)
        }
    }
}
