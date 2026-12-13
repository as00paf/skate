package com.pafoid.skate.engine.terrain

import org.joml.Vector3f

/**
 * Heights in metres (terrain-local) on a `(chunkQuads + 3)²` grid with a one-sample apron, so edge normals match the
 * neighbours. Sample (i, j), i, j in `-1..chunkQuads + 1`, sits at `(cornerX + i × spacing, cornerZ + j × spacing)`.
 */
class TerrainChunkData(
    val cx: Int,
    val cz: Int,
    val chunkQuads: Int,
    val spacing: Float,
    val cornerX: Float,
    val cornerZ: Float,
    val heights: FloatArray,
) {
    val stride: Int = chunkQuads + 3

    init {
        require(heights.size == stride * stride) { "Expected ${stride * stride} heights, got ${heights.size}" }
    }

    /** Derived data (mesh, collider, scatter) must be rebuilt. */
    var dirty = true

    /**
     * [TerrainWeights.LAYERS] bytes per own sample (`(chunkQuads + 1)²`, row-major by Z), summing to 255; null until
     * computed.
     */
    var splat: ByteArray? = null

    /** Per own sample; null until computed. */
    var biomeIds: ByteArray? = null

    /** For `BiomeSource.PAINTED`; null uses the climate map. */
    var paintedBiomeIds: ByteArray? = null

    var scatter: List<ScatterInstance> = emptyList()

    /** Apron included. */
    fun height(i: Int, j: Int): Float = heights[(j + 1) * stride + (i + 1)]

    fun setHeight(i: Int, j: Int, value: Float) {
        heights[(j + 1) * stride + (i + 1)] = value
        dirty = true
    }

    /** Streaming budgets. */
    fun approxBytes(): Long {
        return heights.size * 4L + (splat?.size ?: 0) + (biomeIds?.size ?: 0) + (paintedBiomeIds?.size ?: 0) + scatter.size * 64L
    }

    /** Own samples only (no apron). */
    val minHeight: Float get() = range().first
    val maxHeight: Float get() = range().second

    private fun range(): Pair<Float, Float> {
        var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
        for (j in 0..chunkQuads) for (i in 0..chunkQuads) { val h = height(i, j); if (h < lo) lo = h; if (h > hi) hi = h }
        return lo to hi
    }

    /** Row-major by Z, for `ColliderShape.Heightfield`, whose local origin is this chunk's corner sample. */
    fun colliderHeights(): FloatArray {
        val n = chunkQuads + 1
        val out = FloatArray(n * n)
        for (j in 0 until n) for (i in 0 until n) out[j * n + i] = height(i, j)
        return out
    }

    /** Central differences over the apron. */
    fun normal(i: Int, j: Int, out: Vector3f): Vector3f {
        val dx = height(i + 1, j) - height(i - 1, j)
        val dz = height(i, j + 1) - height(i, j - 1)
        return out.set(-dx, 2f * spacing, -dz).normalize()
    }
}
