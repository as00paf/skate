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
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import org.joml.Vector3f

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
