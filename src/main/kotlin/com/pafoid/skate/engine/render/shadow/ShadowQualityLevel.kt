package com.pafoid.skate.engine.render.shadow

/**
 * Names match the editor's `ShadowQuality` setting, so the engine maps it by name without importing editor code.
 *
 * @param pcfRadius PCF kernel radius in texels: 0 = one hardware 2x2 compare, 1 = 3x3, 2 = 5x5.
 * @param localLayers Layers for spot (1 each) and point (6 each) shadows; 0 disables local shadows.
 */
enum class ShadowQualityLevel(
    val cascadeCount: Int,
    val cascadeResolution: Int,
    val pcfRadius: Int,
    val localResolution: Int,
    val localLayers: Int,
) {
    LOW(cascadeCount = 1, cascadeResolution = 1024, pcfRadius = 0, localResolution = 512, localLayers = 6),
    MEDIUM(cascadeCount = 3, cascadeResolution = 2048, pcfRadius = 1, localResolution = 1024, localLayers = 12),
    HIGH(cascadeCount = 4, cascadeResolution = 2048, pcfRadius = 2, localResolution = 1024, localLayers = LocalShadows.MAX_LAYERS);

    companion object {
        val DEFAULT = MEDIUM

        /** Unknown names give [DEFAULT]. */
        fun fromName(name: String?): ShadowQualityLevel = entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: DEFAULT
    }
}

/** The settings write it; the shadow pass reads it every frame. */
object ShadowSettings {
    const val QUALITY_PROPERTY = "skate.shadowQuality"

    @Volatile
    var quality: ShadowQualityLevel = ShadowQualityLevel.fromName(System.getProperty(QUALITY_PROPERTY))

    fun cycle(): ShadowQualityLevel {
        val all = ShadowQualityLevel.entries
        quality = all[(quality.ordinal + 1) % all.size]
        return quality
    }
}
