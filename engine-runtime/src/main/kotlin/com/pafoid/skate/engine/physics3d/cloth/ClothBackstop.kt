package com.pafoid.skate.engine.physics3d.cloth

import kotlin.math.sqrt

/**
 * Keeps the free particles of a garment from sinking into the body: each may go at most the profile's max inset inward
 * from its animated position, along the normal of the animated grid. Sliding and moving outward stay free.
 * [around] holds four particles per particle: previous and next column, row above and row below.
 */
internal class ClothBackstop(private val around: IntArray, private val pinned: BooleanArray) {
    private val normals = FloatArray(pinned.size * 3)

    fun aim(target: FloatArray) {
        for (i in pinned.indices) {
            val before = around[i * 4] * 3
            val next = around[i * 4 + 1] * 3
            val above = around[i * 4 + 2] * 3
            val below = around[i * 4 + 3] * 3
            val tx = target[next] - target[before]
            val ty = target[next + 1] - target[before + 1]
            val tz = target[next + 2] - target[before + 2]
            val dx = target[below] - target[above]
            val dy = target[below + 1] - target[above + 1]
            val dz = target[below + 2] - target[above + 2]
            val nx = ty * dz - tz * dy
            val ny = tz * dx - tx * dz
            val nz = tx * dy - ty * dx
            val length = sqrt(nx * nx + ny * ny + nz * nz)
            val inverse = if (length > 1e-9f) 1f / length else 0f
            normals[i * 3] = nx * inverse
            normals[i * 3 + 1] = ny * inverse
            normals[i * 3 + 2] = nz * inverse
        }
    }

    fun push(x: FloatArray, target: FloatArray, maxInset: Float) {
        for (i in pinned.indices) {
            val o = i * 3
            val nx = normals[o]
            val ny = normals[o + 1]
            val nz = normals[o + 2]
            val out = (x[o] - target[o]) * nx + (x[o + 1] - target[o + 1]) * ny + (x[o + 2] - target[o + 2]) * nz
            val short = -maxInset - out
            if (!pinned[i] && short > 0f) {
                x[o] += nx * short
                x[o + 1] += ny * short
                x[o + 2] += nz * short
            }
        }
    }
}
