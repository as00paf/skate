package com.pafoid.skate.engine.render

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Per-vertex tangents for a triangle mesh (REN-72), pure: each triangle's tangent along +u from its UV gradient,
 * summed per vertex, then made perpendicular to the vertex normal (Gram-Schmidt) and normalized. Where the UVs give
 * no direction (degenerate or missing), any unit vector perpendicular to the normal is used, so the shader's tangent
 * basis never holds a zero or NaN vector.
 */
object MeshTangents {
    /** Tangents (x, y, z per vertex) of [positions], [normals], [uvs] and [indices]; written into [out] when given. */
    fun compute(positions: FloatArray, normals: FloatArray, uvs: FloatArray, indices: IntArray, out: FloatArray = FloatArray(positions.size)): FloatArray {
        out.fill(0f, 0, positions.size)
        var t = 0
        while (t + 2 < indices.size) {
            val a = indices[t]; val b = indices[t + 1]; val c = indices[t + 2]
            t += 3
            val e1x = positions[b * 3] - positions[a * 3]; val e1y = positions[b * 3 + 1] - positions[a * 3 + 1]; val e1z = positions[b * 3 + 2] - positions[a * 3 + 2]
            val e2x = positions[c * 3] - positions[a * 3]; val e2y = positions[c * 3 + 1] - positions[a * 3 + 1]; val e2z = positions[c * 3 + 2] - positions[a * 3 + 2]
            val du1 = uvs[b * 2] - uvs[a * 2]; val dv1 = uvs[b * 2 + 1] - uvs[a * 2 + 1]
            val du2 = uvs[c * 2] - uvs[a * 2]; val dv2 = uvs[c * 2 + 1] - uvs[a * 2 + 1]
            val det = du1 * dv2 - du2 * dv1
            if (abs(det) < 1e-12f) continue
            val r = 1f / det
            val tx = (e1x * dv2 - e2x * dv1) * r; val ty = (e1y * dv2 - e2y * dv1) * r; val tz = (e1z * dv2 - e2z * dv1) * r
            for (v in intArrayOf(a, b, c)) { out[v * 3] += tx; out[v * 3 + 1] += ty; out[v * 3 + 2] += tz }
        }
        for (v in 0 until positions.size / 3) {
            val nx = normals[v * 3]; val ny = normals[v * 3 + 1]; val nz = normals[v * 3 + 2]
            var tx = out[v * 3]; var ty = out[v * 3 + 1]; var tz = out[v * 3 + 2]
            val d = tx * nx + ty * ny + tz * nz
            tx -= nx * d; ty -= ny * d; tz -= nz * d
            var len = sqrt(tx * tx + ty * ty + tz * tz)
            if (!(len > 1e-6f)) {
                // Perpendicular to the normal: cross with the axis it is least aligned with
                if (abs(nx) < 0.9f) { tx = 0f; ty = nz; tz = -ny } else { tx = -nz; ty = 0f; tz = nx }
                len = sqrt(tx * tx + ty * ty + tz * tz)
                if (!(len > 1e-6f)) { tx = 1f; ty = 0f; tz = 0f; len = 1f }
            }
            out[v * 3] = tx / len; out[v * 3 + 1] = ty / len; out[v * 3 + 2] = tz / len
        }
        return out
    }
}
