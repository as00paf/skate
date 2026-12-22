package com.pafoid.skate.engine.animation.cloth

import com.pafoid.skate.engine.animation.retarget.JointRemap
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile
import com.pafoid.skate.engine.physics3d.cloth.ClothWeightSource

/**
 * How much of each garment vertex follows the cloth: 0 stays on the body bones, 1 is all cloth. [weights] holds one
 * array per part, empty for a part without joints; [top] and [bottom] are the bind-pose heights the free vertices span.
 */
internal class ClothRegion private constructor(val weights: List<FloatArray>, val top: Float, val bottom: Float) {
    val isEmpty: Boolean get() = top - bottom < MIN_HEIGHT

    companion object {
        private const val MIN_HEIGHT = 1e-3f

        fun of(parts: List<MeshPart>, profile: ClothProfile, cutHeight: Float): ClothRegion {
            val painted = profile.weightSource == ClothWeightSource.VERTEX_COLOR_R
            val weights = parts.map { part ->
                FloatArray(part.joints.size / JointRemap.SLOTS) { v ->
                    if (painted) {
                        paintedWeight(part, v)
                    } else {
                        cutWeight(part.vertices[v * 3 + 1], cutHeight, profile.blendBand)
                    }
                }
            }
            var highest = -Float.MAX_VALUE
            var lowest = Float.MAX_VALUE
            forEachPositive(weights) { p, v ->
                val y = parts[p].vertices[v * 3 + 1]
                highest = maxOf(highest, y)
                lowest = minOf(lowest, y)
            }
            return ClothRegion(weights, if (painted) highest else cutHeight, lowest)
        }

        fun isPainted(parts: List<MeshPart>): Boolean =
            parts.any { part -> (0 until part.colors.size / COLOR_FLOATS).any { part.colors[it * COLOR_FLOATS] < 1f } }

        private const val COLOR_FLOATS = 4

        private fun paintedWeight(part: MeshPart, v: Int): Float =
            part.colors.getOrElse(v * COLOR_FLOATS) { 0f }.coerceIn(0f, 1f)

        private fun cutWeight(y: Float, cut: Float, band: Float): Float {
            if (y >= cut) return 0f
            val t = if (band <= 0f) 1f else ((cut - y) / band).coerceAtMost(1f)
            return t * t * (3f - 2f * t)
        }
    }

    inline fun forEachFree(action: (part: Int, vertex: Int) -> Unit) = forEachPositive(weights, action)
}

internal inline fun forEachPositive(weights: List<FloatArray>, action: (part: Int, vertex: Int) -> Unit) {
    for (p in weights.indices) {
        val part = weights[p]
        for (v in part.indices) if (part[v] > 0f) action(p, v)
    }
}
