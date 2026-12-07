package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.assets.meta.ModelCollision
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.CustomCollider3D
import com.pafoid.skate.engine.ecs.components.MeshCollider3D
import com.pafoid.skate.engine.ecs.components.MIN_HULL_POINTS
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The collider a placed model gets from its import settings (PHY-44): BOX is the bounding box, CONVEX a convex hull of
 * the vertices, MESH the exact triangles (static only). NONE, or a model without geometry, gives no collider.
 */
object ModelColliders {
    fun colliderFor(model: `3dModel`): Collider3D? {
        val mode = model.importSettings.collision
        if (mode == ModelCollision.NONE) return null
        val points = model.mesh.flatMap { part -> part.vertices.toList().chunked(3).filter { it.size == 3 }.map { Vector3f(it[0], it[1], it[2]) } }
        if (points.isEmpty()) return null
        return when (mode) {
            ModelCollision.NONE -> null
            ModelCollision.BOX -> {
                val min = Vector3f(points[0]); val max = Vector3f(points[0])
                points.forEach { min.min(it); max.max(it) }
                BoxCollider3D(Vector3f(max).sub(min).mul(0.5f), Vector3f(min).add(max).mul(0.5f))
            }
            ModelCollision.CONVEX -> CustomCollider3D(points.distinct())
            ModelCollision.MESH -> meshCollider(model)
        }
    }

    /** Vertex positions of one model part. */
    fun points(part: MeshPart): List<Vector3f> =
        List(part.vertices.size / 3) { i -> Vector3f(part.vertices[i * 3], part.vertices[i * 3 + 1], part.vertices[i * 3 + 2]) }

    /**
     * Points for a convex hull of [points] (PHY-33): all distinct points when there are at most [maxPoints], else the
     * most extreme point along each of [maxPoints] directions spread over the sphere. Those are all hull vertices, so
     * the hull is the same shape with its fine detail rounded off, and stays within every backend's hull limits.
     */
    fun hullPoints(points: List<Vector3f>, maxPoints: Int = MAX_HULL_POINTS): List<Vector3f> {
        val distinct = points.distinct()
        if (distinct.size <= maxPoints) return distinct.map { Vector3f(it) }
        val picked = LinkedHashSet<Vector3f>()
        val golden = PI * (3.0 - sqrt(5.0))
        for (k in 0 until maxPoints) {
            // Fibonacci sphere: evenly spread unit directions
            val y = 1.0 - 2.0 * (k + 0.5) / maxPoints
            val r = sqrt(1.0 - y * y)
            val dx = (r * cos(golden * k)).toFloat(); val dy = y.toFloat(); val dz = (r * sin(golden * k)).toFloat()
            picked += distinct.maxBy { it.x * dx + it.y * dy + it.z * dz }
        }
        return picked.map { Vector3f(it) }
    }

    /** One convex hull around every vertex of [model] (PHY-33), or empty when it has no geometry. */
    fun convexHull(model: `3dModel`): List<Vector3f> = hullPoints(model.mesh.flatMap(::points))

    /** One convex hull per part of [model] with enough points for a hull (PHY-33). */
    fun partHulls(model: `3dModel`): List<List<Vector3f>> =
        model.mesh.map { hullPoints(points(it)) }.filter { it.size >= MIN_HULL_POINTS }

    /** [model]'s triangles as one indexed list across its parts, or null when it has none. */
    fun triangles(model: `3dModel`): ColliderShape.TriangleMesh? {
        val vertices = ArrayList<Vector3f>()
        val indices = ArrayList<Int>()
        for (part in model.mesh) {
            val base = vertices.size
            vertices += points(part)
            part.indices.forEach { indices += base + it }
        }
        return if (indices.size < 3) null else ColliderShape.TriangleMesh(vertices, indices)
    }

    /** Most points a generated hull keeps; below Jolt's 256-vertex hull limit. */
    const val MAX_HULL_POINTS = 128

    private fun meshCollider(model: `3dModel`): MeshCollider3D? {
        val vertices = ArrayList<Vector3f>()
        val indices = ArrayList<Int>()
        for (part in model.mesh) {
            val base = vertices.size
            for (i in 0 until part.vertices.size / 3) vertices += Vector3f(part.vertices[i * 3], part.vertices[i * 3 + 1], part.vertices[i * 3 + 2])
            part.indices.forEach { indices += base + it }
        }
        return if (indices.size < 3) null else MeshCollider3D(vertices, indices)
    }

    /** Adds the collider [colliderFor] picks to [obj], with a static body when it has none. Returns it, or null. */
    fun applyTo(obj: GameObject, model: `3dModel`): Collider3D? {
        val collider = colliderFor(model) ?: return null
        when (collider) {
            is BoxCollider3D -> obj.addComponent(collider)
            is CustomCollider3D -> obj.addComponent(collider)
            is MeshCollider3D -> obj.addComponent(collider)
            else -> return null
        }
        if (obj.getComponent<RigidBody3D>() == null) obj.addComponent(RigidBody3D(0f, BodyType.Static))
        return collider
    }
}
