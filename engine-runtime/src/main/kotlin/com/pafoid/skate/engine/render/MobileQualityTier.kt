package com.pafoid.skate.engine.render

import com.pafoid.skate.engine.render.lod.LodSettings
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.post.PostProcessQualityCap
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import com.pafoid.skate.engine.terrain.streaming.TerrainStreamingSettings

/**
 * The quality ceiling of mobile players. Each field caps the project's value and never raises it, so a project
 * already set lower keeps its own setting.
 *
 * The defaults: one shadow cascade ([ShadowQualityLevel.LOW]), no SSAO (post-processing capped at
 * [PostProcessQuality.MEDIUM], which keeps bloom and FXAA), no MSAA on the HDR scene target, a doubled LOD pixel
 * error and the Low terrain streaming rings. Bloom is one full-resolution tap with no blur chain, so a half-resolution
 * pass would cost more (extract plus composite) than it saves; the tier keeps it as it is. Water SSR steps follow the
 * post quality unless [maxSsrSteps] caps them (0: IBL reflections only).
 *
 * The fields are tunables: the Android player may pass its own instance after measuring on device.
 */
data class MobileQualityTier(
    val maxShadow: ShadowQualityLevel = ShadowQualityLevel.LOW,
    val maxPostProcess: PostProcessQuality = PostProcessQuality.MEDIUM,
    val maxMsaaSamples: Int = 0,
    /** A floor: higher coarsens sooner. */
    val minLodErrorScale: Float = 2f,
    val maxTerrainQuality: PostProcessQuality = PostProcessQuality.LOW,
    /** Water SSR ray-march steps; 0: IBL reflections only. */
    val maxSsrSteps: Int = Int.MAX_VALUE,
) {
    /** What the engine ends up with. [lodErrorScale] is never null so the tier does not follow the post quality. */
    data class Resolved(
        val shadow: ShadowQualityLevel,
        val postProcess: PostProcessQuality,
        val msaaSamples: Int,
        val lodErrorScale: Float,
        val lodBias: Int?,
        val terrainQuality: PostProcessQuality,
        val ssrSteps: Int,
    )

    /**
     * [projectLodErrorScale] and [projectLodBias] are the project's overrides (null follows its quality tier);
     * [projectQuality] is its graphics quality, which drives the LOD default and the terrain rings.
     */
    fun resolve(
        projectQuality: PostProcessQuality,
        projectShadow: ShadowQualityLevel,
        projectMsaaSamples: Int,
        projectLodErrorScale: Float? = null,
        projectLodBias: Int? = null,
    ): Resolved {
        val projectScale = projectLodErrorScale?.takeIf { it.isFinite() }
            ?: LodSettings.defaults(projectQuality).pixelErrorScale
        return Resolved(
            shadow = minOf(projectShadow, maxShadow),
            postProcess = minOf(projectQuality, maxPostProcess),
            msaaSamples = projectMsaaSamples.coerceIn(0, maxMsaaSamples.coerceAtLeast(0)),
            lodErrorScale = maxOf(projectScale, minLodErrorScale).coerceIn(LodSettings.MIN_SCALE, LodSettings.MAX_SCALE),
            lodBias = projectLodBias,
            terrainQuality = minOf(projectQuality, maxTerrainQuality),
            ssrSteps = PostProcessQualityCap.ssrSteps(minOf(projectQuality, maxPostProcess)).coerceIn(0, maxSsrSteps.coerceAtLeast(0)),
        )
    }

    companion object {
        val DEFAULT = MobileQualityTier()

        /**
         * Writes the engine-wide settings. Call before the renderer creates its scene frame buffer: MSAA is read at
         * creation time (or call `FrameBuffer.setMsaaSamples` afterwards).
         */
        fun apply(resolved: Resolved, postConfig: PostProcessConfig = PostProcessConfig.shared) {
            ShadowSettings.quality = resolved.shadow
            postConfig.quality = resolved.postProcess
            postConfig.maxSsrSteps = resolved.ssrSteps
            MsaaSettings.samples = resolved.msaaSamples
            LodSettings.pixelErrorScale = resolved.lodErrorScale
            LodSettings.bias = resolved.lodBias
            TerrainStreamingSettings.applyQuality(resolved.terrainQuality.name)
        }
    }
}
