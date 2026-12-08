package com.pafoid.skate.engine.render.lod

import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality

/**
 * Project-wide LOD setting for terrain and water (REN-76, REN-53), read every frame by [com.pafoid.skate.engine.render.terrain.TerrainLod]
 * and [com.pafoid.skate.engine.render.water.WaterLod]:
 * - [pixelErrorScale] multiplies their screen-space error threshold (and terrain's hysteresis): above 1 coarsens
 *   sooner, below 1 keeps detail further;
 * - [bias] is added to the chosen level and clamped to the levels that exist: +1 one level coarser everywhere, −1
 *   one finer.
 *
 * Each is null by default and then follows the graphics quality ([quality], the shared post-processing tier the editor
 * and the game already set): see [defaults]. The editor's render settings (REN-53) set them to override the tier.
 */
object LodSettings {
    /** The tier's LOD values. */
    data class Values(val pixelErrorScale: Float, val bias: Int)

    /** Overrides the tier's error scale (null: the tier's). */
    @Volatile
    var pixelErrorScale: Float? = null

    /** Overrides the tier's level bias (null: the tier's). */
    @Volatile
    var bias: Int? = null

    /** The graphics quality whose defaults apply (tests replace it). */
    @Volatile
    var quality: () -> PostProcessQuality = { PostProcessConfig.shared.quality }

    /** Defaults per tier: Low halves the detail budget, Medium and High keep the 2 px threshold, Ultra tightens it. */
    fun defaults(tier: PostProcessQuality): Values = when (tier) {
        PostProcessQuality.LOW -> Values(pixelErrorScale = 2f, bias = 0)
        PostProcessQuality.MEDIUM, PostProcessQuality.HIGH -> Values(pixelErrorScale = 1f, bias = 0)
        PostProcessQuality.ULTRA -> Values(pixelErrorScale = 0.75f, bias = 0)
    }

    /** The values in force: the overrides, else the tier's defaults. The scale is kept within [MIN_SCALE]..[MAX_SCALE]. */
    fun current(): Values {
        val tier = defaults(quality())
        val scale = (pixelErrorScale ?: tier.pixelErrorScale).takeIf { it.isFinite() } ?: tier.pixelErrorScale
        return Values(scale.coerceIn(MIN_SCALE, MAX_SCALE), bias ?: tier.bias)
    }

    /** Clears the overrides (back to the tier's defaults). */
    fun reset() {
        pixelErrorScale = null
        bias = null
    }

    /** [level] moved by [bias] and clamped to `0 until count`. */
    fun biased(level: Int, bias: Int, count: Int): Int = (level + bias).coerceIn(0, (count - 1).coerceAtLeast(0))

    const val MIN_SCALE = 0.25f
    const val MAX_SCALE = 8f
}
