package com.pafoid.skate.engine.physics3d.cloth

import kotlin.math.sqrt

/**
 * A [rows] × [columns] grid, row-major in [positions] with row 0 on top and pinned. Stretch on the grid edges,
 * shear on the diagonals, bend between every second particle of a row or column; a [ClothShape.CYLINDER]
 * wraps its columns. The max distance runs from the profile's top value on row 0 to its bottom value.
 */
fun clothGrid(
    rows: Int,
    columns: Int,
    positions: FloatArray,
    profile: ClothProfile,
    shape: ClothShape = profile.shape,
): ClothTopology {
    require(rows >= 2 && columns >= 1) { "a cloth grid needs at least 2 rows and 1 column" }
    require(positions.size == rows * columns * 3) {
        "positions needs ${rows * columns * 3} floats, got ${positions.size}"
    }
    val grid = GridLayout(rows, columns, shape == ClothShape.CYLINDER && columns >= 3)
    val n = rows * columns
    return ClothTopology(
        rest = positions.copyOf(),
        pinned = BooleanArray(n) { it < columns },
        maxDistance = FloatArray(n) {
            val t = (it / columns).toFloat() / (rows - 1)
            profile.maxDistanceTop + (profile.maxDistanceBottom - profile.maxDistanceTop) * t
        },
        edges = grid.edges(positions, profile),
        triangles = grid.triangles(),
        around = if (grid.wrap) grid.around() else null,
    )
}

private class GridLayout(val rows: Int, val columns: Int, val wrap: Boolean) {
    private val wrapBend = wrap && columns >= 5

    fun idx(r: Int, c: Int) = r * columns + c

    fun right(c: Int, step: Int): Int = when {
        c + step < columns -> c + step
        step == 1 && wrap || step == 2 && wrapBend -> (c + step) % columns
        else -> -1
    }

    fun edges(positions: FloatArray, profile: ClothProfile): ClothEdges {
        val indices = ArrayList<Int>()
        val compliance = ArrayList<Float>()
        fun add(a: Int, b: Int, k: Float) {
            indices += a; indices += b; compliance += k
        }
        for (r in 0 until rows) {
            for (c in 0 until columns) {
                val r1 = right(c, 1)
                val r2 = right(c, 2)
                if (r1 >= 0) add(idx(r, c), idx(r, r1), profile.stretchCompliance)
                if (r + 1 < rows) add(idx(r, c), idx(r + 1, c), profile.stretchCompliance)
                if (r + 1 < rows && r1 >= 0) {
                    add(idx(r, c), idx(r + 1, r1), profile.shearCompliance)
                    add(idx(r, r1), idx(r + 1, c), profile.shearCompliance)
                }
                if (r2 >= 0) add(idx(r, c), idx(r, r2), profile.bendCompliance)
                if (r + 2 < rows) add(idx(r, c), idx(r + 2, c), profile.bendCompliance)
            }
        }
        val pairs = indices.toIntArray()
        val lengths = FloatArray(compliance.size) { restDistance(positions, pairs[it * 2], pairs[it * 2 + 1]) }
        return ClothEdges(pairs, lengths, compliance.toFloatArray())
    }

    fun around() = IntArray(rows * columns * 4) {
        val r = it / 4 / columns
        val c = it / 4 % columns
        when (it % 4) {
            0 -> idx(r, (c + columns - 1) % columns)
            1 -> idx(r, (c + 1) % columns)
            2 -> idx(maxOf(r - 1, 0), c)
            else -> idx(minOf(r + 1, rows - 1), c)
        }
    }

    fun triangles(): IntArray {
        val out = ArrayList<Int>()
        for (r in 0 until rows - 1) {
            for (c in 0 until columns) {
                val r1 = right(c, 1)
                if (r1 >= 0) {
                    val a = idx(r, c); val b = idx(r, r1); val d = idx(r + 1, c); val e = idx(r + 1, r1)
                    out += a; out += b; out += d
                    out += b; out += e; out += d
                }
            }
        }
        return out.toIntArray()
    }
}

private fun restDistance(p: FloatArray, a: Int, b: Int): Float {
    val dx = p[a * 3] - p[b * 3]
    val dy = p[a * 3 + 1] - p[b * 3 + 1]
    val dz = p[a * 3 + 2] - p[b * 3 + 2]
    return sqrt(dx * dx + dy * dy + dz * dz)
}
