package com.pafoid.skate.engine.render.lod

import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality

/**
 * Project-wide LOD setting for terrain and water:
 * - [pixelErrorScale] multiplies the screen-space error threshold (and terrain's hysteresis): above 1 coarsens sooner;
 * - [bias] is added to the chosen level and clamped to the levels that exist.
 * Null follows the graphics [quality] tier: see [defaults].
 */
object LodSettings {
    data class Values(val pixelErrorScale: Float, val bias: Int)

    @Volatile
    var pixelErrorScale: Float? = null

    @Volatile
    var bias: Int? = null

    @Volatile
    var quality: () -> PostProcessQuality = { PostProcessConfig.shared.quality }

    /** Low halves the detail budget, Medium and High keep the 2 px threshold, Ultra tightens it. */
    fun defaults(tier: PostProcessQuality): Values = when (tier) {
        PostProcessQuality.LOW -> Values(pixelErrorScale = 2f, bias = 0)
        PostProcessQuality.MEDIUM, PostProcessQuality.HIGH -> Values(pixelErrorScale = 1f, bias = 0)
        PostProcessQuality.ULTRA -> Values(pixelErrorScale = 0.75f, bias = 0)
    }

    fun current(): Values {
        val tier = defaults(quality())
        val scale = (pixelErrorScale ?: tier.pixelErrorScale).takeIf { it.isFinite() } ?: tier.pixelErrorScale
        return Values(scale.coerceIn(MIN_SCALE, MAX_SCALE), bias ?: tier.bias)
    }

    fun reset() {
        pixelErrorScale = null
        bias = null
    }

    fun biased(level: Int, bias: Int, count: Int): Int = (level + bias).coerceIn(0, (count - 1).coerceAtLeast(0))

    const val MIN_SCALE = 0.25f
    const val MAX_SCALE = 8f
}
