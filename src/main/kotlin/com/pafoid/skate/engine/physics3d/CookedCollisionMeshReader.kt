package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.assets.cooked.CookedModels
import com.pafoid.skate.engine.assets.cooked.ModelData
import org.joml.Vector3f

/**
 * Collision triangles from a cooked model (PHY-63, AST-72): the `.skmodel` an export writes beside each packed model.
 * Pure Kotlin, so an exported game builds mesh colliders without Assimp on every platform. The cooked positions already
 * hold the node transforms and the `.meta` import transform, as [AssimpCollisionMeshReader] reads them in the editor.
 */
object CookedCollisionMeshReader {
    /** The triangles of the cooked companion of the model at [path], or null when it has none (or it is stale). */
    fun read(path: String): ColliderShape.TriangleMesh? =
        CookedModels.readFile(path)?.let { triangles(CookedModels.model(it, path)) }

    /**
     * Every part's triangles in one mesh. A face left as a point or a line, or a triangle with a repeated corner, is
     * dropped: it has no area to collide with.
     */
    fun triangles(model: ModelData): ColliderShape.TriangleMesh {
        val vertices = ArrayList<Vector3f>()
        val indices = ArrayList<Int>()
        for (part in model.parts) {
            val base = vertices.size
            val count = part.positions.size / 3
            for (v in 0 until count) vertices += Vector3f(part.positions[v * 3], part.positions[v * 3 + 1], part.positions[v * 3 + 2])
            val ids = part.indices
            for (t in 0 until ids.size / 3) {
                val a = ids[t * 3]
                val b = ids[t * 3 + 1]
                val c = ids[t * 3 + 2]
                if (a == b || b == c || a == c || maxOf(a, b, c) >= count || minOf(a, b, c) < 0) continue
                indices += base + a; indices += base + b; indices += base + c
            }
        }
        return ColliderShape.TriangleMesh(vertices, indices)
    }
}
