package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.assets.cooked.CookedModelFormat
import com.pafoid.skate.engine.assets.cooked.ImportCache
import com.pafoid.skate.engine.assets.cooked.ModelData
import com.pafoid.skate.engine.assets.loaders.CachedModelReader
import org.joml.Vector3f

/**
 * Pure Kotlin, so an exported game builds mesh colliders without Assimp; positions already hold the node and import
 * transforms.
 */
object CookedCollisionMeshReader {
    private val cooked = CachedModelReader(cacheFor = ImportCache::forFile)

    /**
     * The triangles of the cooked model at [path]: its `.skmodel` beside it, or its entry in the import cache of the
     * project holding it (cooked on a miss). Null when it has neither, or the sibling is stale outside a project.
     */
    fun read(path: String): ColliderShape.TriangleMesh? =
        cooked.read(path)?.model?.let(::triangles)

    /** The triangles of [data], the cooked form of the model at [path]. */
    fun read(data: ByteArray, path: String): ColliderShape.TriangleMesh? =
        CookedModelFormat.decode(data, path).model?.let(::triangles)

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
