package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.CollisionMeshes
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import org.joml.Vector3f

/**
 * A body carrying it is always static. Bad triangles are dropped; with none left it is a 1 m quad. With [meshRef],
 * triangles come from [CollisionMeshes] and the inline arrays stay empty in the scene file; a model that fails to load
 * adds nothing (no quad fallback) and `PhysicsSystem` publishes `CollisionMeshUnavailable` once.
 */
@Serializable
data class MeshCollider3D(
    val vertices: List<@Contextual Vector3f> = DEFAULT_MESH_VERTICES,
    val indices: List<Int> = DEFAULT_MESH_INDICES,
    @Contextual override val offset: Vector3f = Vector3f(),
    @field:AssetRef(AssetFolder.MODELS) var meshRef: String? = null,
) : Component(), Collider3D {

    override val staticOnly: Boolean get() = true

    override fun toShapeOrNull(): ColliderShape? {
        val ref = meshRef
        return if (ref.isNullOrBlank()) inlineShape() else CollisionMeshes.get(ref)
    }

    /** The simulated shape; an unavailable [meshRef] model gives the 1 m quad here (bodies use [toShapeOrNull]). */
    override fun toShape(): ColliderShape = toShapeOrNull() ?: ColliderShape.TriangleMesh(DEFAULT_MESH_VERTICES, DEFAULT_MESH_INDICES)

    private fun inlineShape(): ColliderShape {
        val valid = indices.chunked(3)
            .filter { tri -> tri.size == 3 && tri.all { it in vertices.indices } }
            .flatten()
        return if (valid.isEmpty()) ColliderShape.TriangleMesh(DEFAULT_MESH_VERTICES, DEFAULT_MESH_INDICES)
        else ColliderShape.TriangleMesh(vertices.map { Vector3f(it) }, valid)
    }
}

// Fresh mutable lists per use: undo and redo refill a collider's lists in place (ComponentValues.write)
private val DEFAULT_MESH_VERTICES: List<Vector3f> get() = arrayListOf(
    Vector3f(-1f, 0f, -1f), Vector3f(1f, 0f, -1f), Vector3f(1f, 0f, 1f), Vector3f(-1f, 0f, 1f),
)
private val DEFAULT_MESH_INDICES: List<Int> get() = arrayListOf(0, 2, 1, 0, 3, 2)

/** A collider whose triangles come from the model with asset GUID [meshRef]; no inline triangles are stored. */
fun meshColliderFromModel(meshRef: String, offset: Vector3f = Vector3f()) = MeshCollider3D(emptyList(), emptyList(), offset, meshRef)

/** Builds a collider from a triangle list, sharing equal vertices. */
fun meshColliderFromTriangles(triangles: List<Triple<Vector3f, Vector3f, Vector3f>>, offset: Vector3f = Vector3f()): MeshCollider3D {
    val vertices = ArrayList<Vector3f>()
    val lookup = HashMap<Vector3f, Int>()
    val indices = ArrayList<Int>(triangles.size * 3)
    triangles.forEach { (a, b, c) ->
        listOf(a, b, c).forEach { v -> indices += lookup.getOrPut(Vector3f(v)) { vertices += Vector3f(v); vertices.size - 1 } }
    }
    return MeshCollider3D(vertices, indices, offset)
}
