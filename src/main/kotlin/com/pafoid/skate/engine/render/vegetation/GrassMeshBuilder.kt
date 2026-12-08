package com.pafoid.skate.engine.render.vegetation

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The grass clump mesh (REN-29 §3.2), pure: [GrassParams.blades] tapered blades around the origin, roots on y = 0,
 * each 5 vertices (root pair, middle pair, tip) and 3 triangles. Blades lean outwards a little and spread with the
 * golden angle, so a clump reads as a tuft from any side; the material is double-sided.
 *
 * Vertex colours carry the root-to-tip gradient in rgb and the height in the clump (0 root, 1 tip) in alpha, which
 * the `GRASS` wind profile reads (`wind.glsl`). Normals lean up (the usual grass trick) so a patch shades like a lawn
 * instead of a field of cards.
 */
object GrassMeshBuilder {

    class Mesh(
        val positions: FloatArray,
        val normals: FloatArray,
        val uvs: FloatArray,
        val tangents: FloatArray,
        val colors: FloatArray,
        val indices: IntArray,
    ) {
        val vertexCount: Int get() = positions.size / 3
    }

    const val VERTICES_PER_BLADE = 5
    const val TRIANGLES_PER_BLADE = 3
    const val MAX_BLADES = 64

    private const val GOLDEN_ANGLE = 2.39996323f

    fun build(params: GrassParams): Mesh {
        val blades = params.blades.coerceIn(1, MAX_BLADES)
        val height = params.height.coerceAtLeast(0.01f)
        val width = params.width.coerceAtLeast(0.001f)
        val spread = params.spread.coerceAtLeast(0f)
        val root = colour(params.rootColor, 0.16f, 0.30f, 0.07f)
        val tip = colour(params.tipColor, 0.45f, 0.62f, 0.20f)
        val tallest = height * 1.25f
        val n = blades * VERTICES_PER_BLADE
        val positions = FloatArray(n * 3)
        val normals = FloatArray(n * 3)
        val uvs = FloatArray(n * 2)
        val tangents = FloatArray(n * 3)
        val colors = FloatArray(n * 4)
        val indices = IntArray(blades * TRIANGLES_PER_BLADE * 3)
        var v = 0
        var i = 0
        for (b in 0 until blades) {
            // Deterministic per blade: where its root sits, which way it faces, how tall and how much it leans
            val r = hash(b)
            val angle = b * GOLDEN_ANGLE
            val dist = spread * sqrt((b + 0.5f) / blades)
            val rx = cos(angle) * dist
            val rz = sin(angle) * dist
            val facing = angle + 1.3f + r * 1.2f
            val ax = cos(facing); val az = sin(facing) // across the blade
            val h = height * (0.75f + 0.5f * hash(b + 101))
            val lean = 0.15f + 0.25f * hash(b + 202)
            // Leans outwards from the clump centre (or along its normal for the centre blade)
            val ox = if (dist > 1e-4f) rx / dist else -az
            val oz = if (dist > 1e-4f) rz / dist else ax
            // Face normal: perpendicular to the width, tilted up
            val nx = -az * 0.4f; val ny = 1f; val nz = ax * 0.4f
            val nl = sqrt(nx * nx + ny * ny + nz * nz)
            val base = v
            fun vertex(across: Float, t: Float, u: Float) {
                val bend = lean * h * t * t
                positions[v * 3] = rx + ax * across + ox * bend
                positions[v * 3 + 1] = h * t
                positions[v * 3 + 2] = rz + az * across + oz * bend
                normals[v * 3] = nx / nl; normals[v * 3 + 1] = ny / nl; normals[v * 3 + 2] = nz / nl
                tangents[v * 3] = ax; tangents[v * 3 + 1] = 0f; tangents[v * 3 + 2] = az
                uvs[v * 2] = u; uvs[v * 2 + 1] = t
                colors[v * 4] = root[0] + (tip[0] - root[0]) * t
                colors[v * 4 + 1] = root[1] + (tip[1] - root[1]) * t
                colors[v * 4 + 2] = root[2] + (tip[2] - root[2]) * t
                colors[v * 4 + 3] = t * h / tallest // 0 at the root, 1 at the tip of the tallest blade
                v++
            }
            val half = width * 0.5f
            vertex(-half, 0f, 0f)
            vertex(half, 0f, 1f)
            vertex(-half * 0.6f, 0.55f, 0.2f)
            vertex(half * 0.6f, 0.55f, 0.8f)
            vertex(0f, 1f, 0.5f)
            // Counter-clockwise seen from the normal side
            for (tri in intArrayOf(0, 1, 3, 0, 3, 2, 2, 3, 4)) indices[i++] = base + tri
        }
        return Mesh(positions, normals, uvs, tangents, colors, indices)
    }

    /** Height of the tallest possible blade (bounds: blades reach 1.25 × [GrassParams.height]). */
    fun maxHeight(params: GrassParams): Float = params.height.coerceAtLeast(0.01f) * 1.25f

    private fun colour(c: List<Float>, r: Float, g: Float, b: Float): FloatArray =
        if (c.size >= 3) floatArrayOf(c[0], c[1], c[2]) else floatArrayOf(r, g, b)

    /** A fixed 0..1 value per integer (a mesh is the same on every run, no random stream needed). */
    private fun hash(x: Int): Float {
        var h = x * -0x61c88647
        h = h xor (h ushr 15)
        h *= 0x2c1b3c6d
        h = h xor (h ushr 12)
        return (h ushr 8) / 16777216f
    }
}
