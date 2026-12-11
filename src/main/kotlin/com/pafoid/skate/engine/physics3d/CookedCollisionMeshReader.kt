package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.assets.cooked.CookedModels
import com.pafoid.skate.engine.assets.cooked.ModelData
import org.joml.Vector3f

/**
 * Pure Kotlin, so an exported game builds mesh colliders without Assimp; positions already hold the node and import
 * transforms.
 */
object CookedCollisionMeshReader {
    /** The triangles of the cooked companion of the model at [path], or null when it has none (or it is stale). */
    fun read(path: String): ColliderShape.TriangleMesh? =
        CookedModels.readFile(path)?.let { triangles(CookedModels.model(it, path)) }

    /** Faces without area (a point, a line, a repeated corner) are dropped. */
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
