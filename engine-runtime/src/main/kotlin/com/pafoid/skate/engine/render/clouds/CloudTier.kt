package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality

/** How clouds are drawn, cheapest first. */
enum class CloudTier { OFF, FLAT, VOLUMETRIC }

/** The component's quality override: [AUTO] follows the project's graphics quality. */
enum class CloudQuality { AUTO, OFF, FLAT, VOLUMETRIC }

/** Engine-wide cloud ceiling: mobile players lower [maxTier] through `MobileQualityTier`. */
object CloudSettings {
    @Volatile
    var maxTier: CloudTier = CloudTier.VOLUMETRIC
}

object CloudTiers {
    /**
     * The tier a frame draws: the component's [quality] (AUTO: flat on LOW graphics, volumetric above), capped by
     * [maxTier], and flat when [volumetricAvailable] is false (no 3D textures on the device, or no march pass).
     */
    fun resolve(
        quality: CloudQuality,
        graphics: PostProcessQuality,
        maxTier: CloudTier = CloudSettings.maxTier,
        volumetricAvailable: Boolean = false,
    ): CloudTier {
        val wanted = when (quality) {
            CloudQuality.OFF -> CloudTier.OFF
            CloudQuality.FLAT -> CloudTier.FLAT
            CloudQuality.VOLUMETRIC -> CloudTier.VOLUMETRIC
            CloudQuality.AUTO -> if (graphics == PostProcessQuality.LOW) CloudTier.FLAT else CloudTier.VOLUMETRIC
        }
        val capped = minOf(wanted, maxTier)
        return if (capped == CloudTier.VOLUMETRIC && !volumetricAvailable) CloudTier.FLAT else capped
    }

    /** [resolve] for [component], OFF when it is missing or disabled. */
    fun resolve(
        component: CloudLayerComponent?,
        graphics: PostProcessQuality,
        volumetricAvailable: Boolean = false,
    ): CloudTier {
        if (component == null || !component.enabled) return CloudTier.OFF
        return resolve(component.quality, graphics, CloudSettings.maxTier, volumetricAvailable)
    }
}
