package com.pafoid.skate.engine.render.shadow

/**
 * Names match the editor's `ShadowQuality`, mapped by name without importing editor code.
 * @param pcfRadius 0 = one hardware 2x2 compare, 1 = 3x3, 2 = 5x5.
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

    /**
     * Local shadow layers whose light did not move but whose casters did, redrawn per frame; the others keep their
     * last depth for a few frames, taking turns. A light that moved or changed layers is always redrawn. Unlimited by
     * default; mobile players lower it.
     */
    @Volatile
    var localUpdatesPerFrame: Int = Int.MAX_VALUE

    /** Caps over [quality]; unlimited by default, mobile players lower them (`MobileQualityTier`). */
    @Volatile
    var budget: ShadowBudget = ShadowBudget.UNLIMITED

    fun cycle(): ShadowQualityLevel {
        val all = ShadowQualityLevel.entries
        quality = all[(quality.ordinal + 1) % all.size]
        return quality
    }
}
