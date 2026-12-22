package com.pafoid.skate.engine.animation.cloth

import org.joml.Matrix4f
import org.joml.Vector3f

/**
 * Orthonormal frames of a row-major particle grid: origin at the particle, X along its row, Y up its column, Z out of
 * the surface. [wrap] joins the last column to the first.
 */
internal class ClothFrames(private val rows: Int, private val columns: Int, private val wrap: Boolean) {
    private val tangent = Vector3f()
    private val up = Vector3f()
    private val normal = Vector3f()

    /** Where the neighbours are collinear the surface has no normal: [out] keeps its rotation and only moves. */
    fun frame(positions: FloatArray, i: Int, out: Matrix4f): Matrix4f {
        val r = i / columns
        val c = i % columns
        between(positions, r * columns + column(c - 1), r * columns + column(c + 1), tangent)
        between(positions, (r + 1).coerceAtMost(rows - 1) * columns + c, (r - 1).coerceAtLeast(0) * columns + c, up)
        tangent.cross(up, normal)
        if (normal.lengthSquared() > MIN_AREA_SQUARED) {
            tangent.normalize()
            normal.normalize()
            normal.cross(tangent, up)
            out.m00(tangent.x).m01(tangent.y).m02(tangent.z)
            out.m10(up.x).m11(up.y).m12(up.z)
            out.m20(normal.x).m21(normal.y).m22(normal.z)
        }
        return out.setTranslation(positions[i * 3], positions[i * 3 + 1], positions[i * 3 + 2])
    }

    private fun column(c: Int) = if (wrap) Math.floorMod(c, columns) else c.coerceIn(0, columns - 1)

    private fun between(p: FloatArray, from: Int, to: Int, out: Vector3f) {
        val a = from * 3
        val b = to * 3
        out.set(p[b] - p[a], p[b + 1] - p[a + 1], p[b + 2] - p[a + 2])
    }

    private companion object {
        const val MIN_AREA_SQUARED = 1e-14f
    }
}
