package com.pafoid.skate.engine.render.terrain.deform

/**
 * Rectangles of texels to upload. An upload costs more than its few texels, so rectangles close to each other go as
 * one, with the unchanged texels between them.
 */
internal class ChangedBoxes {
    /** Four per box: from x, z (inclusive) to x, z. */
    private var edges = IntArray(64)
    private var count = 0

    fun clear() { count = 0 }

    /** An empty box is left out. */
    fun add(x0: Int, z0: Int, x1: Int, z1: Int) {
        if (x1 <= x0 || z1 <= z0) return
        if (4 * count + 4 > edges.size) edges = edges.copyOf(edges.size * 2)
        edges[4 * count] = x0
        edges[4 * count + 1] = z0
        edges[4 * count + 2] = x1
        edges[4 * count + 3] = z1
        count++
    }

    /** [action] gets x, z, width and height. */
    fun forEachUpload(action: (Int, Int, Int, Int) -> Unit) {
        if (count > 1) merge()
        for (b in 0 until count) {
            val x = edges[4 * b]
            val z = edges[4 * b + 1]
            action(x, z, edges[4 * b + 2] - x, edges[4 * b + 3] - z)
        }
    }

    private fun merge() {
        var x0 = Int.MAX_VALUE
        var z0 = Int.MAX_VALUE
        var x1 = Int.MIN_VALUE
        var z1 = Int.MIN_VALUE
        for (b in 0 until count) {
            x0 = minOf(x0, edges[4 * b])
            z0 = minOf(z0, edges[4 * b + 1])
            x1 = maxOf(x1, edges[4 * b + 2])
            z1 = maxOf(z1, edges[4 * b + 3])
        }
        if ((x1 - x0).toLong() * (z1 - z0) > ONE_UPLOAD_TEXELS) return
        clear()
        add(x0, z0, x1, z1)
    }

    private companion object {
        const val ONE_UPLOAD_TEXELS = 16384L
    }
}
