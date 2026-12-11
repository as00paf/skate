package com.pafoid.skate.engine.render.vegetation

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The baker and the far-LOD shader must agree, so both derive it from the last mesh LOD's vertices. Each view is a
 * square tile [side] model units wide, centred on the Y axis, from [bottom] up, with a [MARGIN] so mipmaps don't bleed
 * between tiles.
 *
 * [VIEWS] tiles across: albedo + alpha on top, object-space normals (0..1) below, image rows top-down. View *i* is seen
 * from (sin θ, 0, cos θ), θ = 2π·i / [VIEWS].
 */
data class ImpostorFrame(val side: Float, val bottom: Float) {

    data class Views(val first: Int, val second: Int, val blend: Float)

    companion object {
        const val VIEWS = 8
        const val TILE = 128
        const val MARGIN = 0.04f

        /** Vertex positions as xyz triples. */
        fun of(parts: List<FloatArray>): ImpostorFrame {
            var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var r2 = 0f
            for (v in parts) for (i in 0 until v.size / 3) {
                val x = v[i * 3]; val y = v[i * 3 + 1]; val z = v[i * 3 + 2]
                if (y < minY) minY = y; if (y > maxY) maxY = y
                r2 = maxOf(r2, x * x + z * z)
            }
            if (minY > maxY) { minY = 0f; maxY = 1f }
            val height = maxY - minY
            val side = maxOf(2f * sqrt(r2), height, 1e-3f) * (1f + 2f * MARGIN)
            return ImpostorFrame(side, (minY + maxY) * 0.5f - side * 0.5f)
        }

        /** From the model towards the camera. */
        fun viewDirection(i: Int): Pair<Float, Float> {
            val theta = 2.0 * PI * i / VIEWS
            return sin(theta).toFloat() to cos(theta).toFloat()
        }

        /** Mirrors the shader's view selection (shader_3d_default.glsl, IMPOSTOR). */
        fun views(dirX: Float, dirZ: Float): Views {
            val turns = (atan2(dirX.toDouble(), dirZ.toDouble()) / (2.0 * PI)).let { it - floor(it) }
            val view = turns * VIEWS
            val first = floor(view).toInt() % VIEWS
            return Views(first, (first + 1) % VIEWS, (view - floor(view)).toFloat())
        }

        /** Keeps alpha, so linear filtering and mipmaps don't pull black into the silhouette. */
        fun dilate(argb: IntArray, width: Int, height: Int, iterations: Int = 4) {
            var covered = BooleanArray(argb.size) { (argb[it] ushr 24) != 0 }
            repeat(iterations) {
                val next = covered.copyOf()
                for (y in 0 until height) for (x in 0 until width) {
                    val i = y * width + x
                    if (covered[i]) continue
                    var r = 0; var g = 0; var b = 0; var n = 0
                    for ((dx, dy) in NEIGHBOURS) {
                        val nx = x + dx; val ny = y + dy
                        if (nx < 0 || ny < 0 || nx >= width || ny >= height) continue
                        val j = ny * width + nx
                        if (!covered[j]) continue
                        val c = argb[j]
                        r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF; n++
                    }
                    if (n == 0) continue
                    argb[i] = (argb[i] and -0x1000000) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
                    next[i] = true
                }
                covered = next
            }
        }

        private val NEIGHBOURS = arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
    }
}
