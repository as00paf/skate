package com.pafoid.skate.engine.environment

import kotlin.math.floor

/**
 * A cell is sea when it lies below sea level **and** connects (4-neighbours) to the grid border through such cells, so
 * inland basins stay dry. Outside the grid it is all open sea. Immutable: built on a worker, read by the renderer, the
 * underwater view and physics.
 *
 * @param depth sea level minus the ground height per cell (negative on land)
 */
class OceanMask(
    val originX: Float,
    val originZ: Float,
    val spacing: Float,
    val side: Int,
    val seaLevel: Float,
    private val sea: BooleanArray,
    private val depth: FloatArray,
) {
    init {
        require(side >= 1 && sea.size == side * side && depth.size == side * side) { "Expected $side² cells" }
    }

    val size: Float get() = (side - 1) * spacing

    fun isSeaCell(i: Int, j: Int): Boolean = sea[j * side + i]

    fun depthCell(i: Int, j: Int): Float = depth[j * side + i]

    /** The nearest cell, or anywhere outside the grid. */
    fun isSea(x: Float, z: Float): Boolean {
        val i = cell(x, originX); val j = cell(z, originZ)
        if (i < 0 || j < 0 || i >= side || j >= side) return true
        return sea[j * side + i]
    }

    /** Bilinear inside, [Float.POSITIVE_INFINITY] outside. */
    fun depthAt(x: Float, z: Float): Float {
        val fx = (x - originX) / spacing; val fz = (z - originZ) / spacing
        if (fx < 0f || fz < 0f || fx > side - 1 || fz > side - 1) return Float.POSITIVE_INFINITY
        if (side < 2) return depth[0]
        val i = floor(fx).toInt().coerceAtMost(side - 2).coerceAtLeast(0)
        val j = floor(fz).toInt().coerceAtMost(side - 2).coerceAtLeast(0)
        val u = fx - i; val v = fz - j
        val a = depth[j * side + i] + (depth[j * side + i + 1] - depth[j * side + i]) * u
        val b = depth[(j + 1) * side + i] + (depth[(j + 1) * side + i + 1] - depth[(j + 1) * side + i]) * u
        return a + (b - a) * v
    }

    /**
     * For the R8 mask texture: 0 on land; on sea `128 + 127 × saturate(depth / shoalingDepth)`, so linear filtering
     * puts the shoreline at 64 and the shader reads the shoaling factor back.
     */
    fun texels(shoalingDepth: Float, out: ByteArray = ByteArray(side * side)): ByteArray {
        val inv = if (shoalingDepth > 0f) 1f / shoalingDepth else Float.POSITIVE_INFINITY
        for (c in 0 until side * side) {
            out[c] = if (!sea[c]) 0 else (128 + (127f * (depth[c] * inv).coerceIn(0f, 1f)).toInt()).toByte()
        }
        return out
    }

    private fun cell(v: Float, origin: Float): Int = floor((v - origin) / spacing + 0.5f).toInt()

    companion object {
        /** Flood fill from the border; O(cells), one int queue. */
        fun build(originX: Float, originZ: Float, spacing: Float, side: Int, seaLevel: Float, height: (Int, Int) -> Float): OceanMask {
            val n = side * side
            val depth = FloatArray(n)
            for (j in 0 until side) for (i in 0 until side) depth[j * side + i] = seaLevel - height(i, j)
            val sea = BooleanArray(n)
            val queue = IntArray(n)
            var head = 0; var tail = 0
            fun seed(c: Int) {
                if (!sea[c] && depth[c] > 0f) { sea[c] = true; queue[tail++] = c }
            }
            for (k in 0 until side) {
                seed(k); seed((side - 1) * side + k); seed(k * side); seed(k * side + side - 1)
            }
            while (head < tail) {
                val c = queue[head++]
                val i = c % side; val j = c / side
                if (i > 0) seed(c - 1)
                if (i < side - 1) seed(c + 1)
                if (j > 0) seed(c - side)
                if (j < side - 1) seed(c + side)
            }
            return OceanMask(originX, originZ, spacing, side, seaLevel, sea, depth)
        }
    }
}
