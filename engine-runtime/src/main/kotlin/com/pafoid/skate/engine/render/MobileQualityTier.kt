package com.pafoid.skate.engine.render

import com.pafoid.skate.engine.render.clouds.CloudSettings
import com.pafoid.skate.engine.render.clouds.CloudTier
import com.pafoid.skate.engine.render.lod.LodSettings
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.post.PostProcessQualityCap
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.shadow.ShadowBudget
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import com.pafoid.skate.engine.render.terrain.deform.DeformationField
import com.pafoid.skate.engine.render.terrain.deform.MeshTrailSettings
import com.pafoid.skate.engine.render.texture.TextureQualityLevel
import com.pafoid.skate.engine.render.texture.TextureQualitySettings
import com.pafoid.skate.engine.terrain.streaming.TerrainStreamingSettings

/**
 * The quality ceiling of mobile players. Each field caps the project's value and never raises it, so a project
 * already set lower keeps its own setting.
 *
 * The defaults: one shadow cascade ([ShadowQualityLevel.LOW]), no SSAO (post-processing capped at
 * [PostProcessQuality.MEDIUM], which keeps bloom and FXAA), no MSAA on the scene, 4x anisotropy, a doubled LOD pixel
 * error, the Low terrain streaming rings and [MOBILE_SHADOWS] (sun shadows only, over a shorter distance). Bloom is
 * one full-resolution tap with no blur chain, so a half-resolution pass would cost more (extract plus composite) than
 * it saves; the tier keeps it as it is. Water SSR steps follow the post quality unless [maxSsrSteps] caps them (0: IBL
 * reflections only). Clouds stay the flat layer ([maxClouds]): a volumetric march costs 3D-texture bandwidth a
 * CPU-bound phone cannot spare.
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
    /** Caps below the lowest shadow level; desktop players keep [ShadowBudget.UNLIMITED]. */
    val shadowBudget: ShadowBudget = MOBILE_SHADOWS,
    val maxClouds: CloudTier = CloudTier.FLAT,
    /** Trails on meshes: 1024 texels of 5 cm show them 25 m around the camera, for a quarter of the memory. */
    val meshTrailTexels: Int = 1024,
    val maxTexture: TextureQualityLevel = TextureQualityLevel.MEDIUM,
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
        val shadowBudget: ShadowBudget = ShadowBudget.UNLIMITED,
        val clouds: CloudTier = CloudTier.VOLUMETRIC,
        val meshTrailTexels: Int = DeformationField.DEFAULT_SIZE,
        val texture: TextureQualityLevel = TextureQualityLevel.HIGH,
    )

    /** A project's own LOD values; null follows its quality. */
    data class LodOverrides(val errorScale: Float? = null, val bias: Int? = null)

    /**
     * [projectQuality] is its graphics quality, which drives the LOD default and the terrain rings.
     */
    fun resolve(
        projectQuality: PostProcessQuality,
        projectShadow: ShadowQualityLevel,
        projectMsaaSamples: Int,
        projectLod: LodOverrides = LodOverrides(),
        projectTexture: TextureQualityLevel = TextureQualityLevel.HIGH,
    ): Resolved {
        val projectScale = projectLod.errorScale?.takeIf { it.isFinite() }
            ?: LodSettings.defaults(projectQuality).pixelErrorScale
        return Resolved(
            shadow = minOf(projectShadow, maxShadow),
            postProcess = minOf(projectQuality, maxPostProcess),
            msaaSamples = projectMsaaSamples.coerceIn(0, maxMsaaSamples.coerceAtLeast(0)),
            lodErrorScale = maxOf(projectScale, minLodErrorScale).coerceIn(LodSettings.MIN_SCALE, LodSettings.MAX_SCALE),
            lodBias = projectLod.bias,
            terrainQuality = minOf(projectQuality, maxTerrainQuality),
            ssrSteps = PostProcessQualityCap.ssrSteps(minOf(projectQuality, maxPostProcess))
                .coerceIn(0, maxSsrSteps.coerceAtLeast(0)),
            shadowBudget = shadowBudget,
            clouds = maxClouds,
            meshTrailTexels = meshTrailTexels,
            texture = minOf(projectTexture, maxTexture),
        )
    }

    companion object {
        /**
         * Sun shadows only, out to [MOBILE_SHADOW_DISTANCE] m. On a Pixel 8 Pro the Showcase is CPU-bound and
         * local light faces were most of the shadow pass's cost (sun-only 15.0 fps against 13.2, no
         * shadows 16.3, throttled); a smaller map saved almost nothing, so the level's resolution stays.
         */
        val MOBILE_SHADOWS = ShadowBudget(maxLocalLayers = 0, maxDistance = MOBILE_SHADOW_DISTANCE)

        const val MOBILE_SHADOW_DISTANCE = 30f

        val DEFAULT = MobileQualityTier()

        /**
         * Writes the engine-wide settings; the renderer picks them up on its next frame.
         */
        fun apply(resolved: Resolved, postConfig: PostProcessConfig = PostProcessConfig.shared) {
            ShadowSettings.quality = resolved.shadow
            ShadowSettings.budget = resolved.shadowBudget
            postConfig.quality = resolved.postProcess
            postConfig.maxSsrSteps = resolved.ssrSteps
            MsaaSettings.samples = resolved.msaaSamples
            LodSettings.pixelErrorScale = resolved.lodErrorScale
            LodSettings.bias = resolved.lodBias
            TerrainStreamingSettings.applyQuality(resolved.terrainQuality.name)
            CloudSettings.maxTier = resolved.clouds
            MeshTrailSettings.windowTexels = resolved.meshTrailTexels
            TextureQualitySettings.level = resolved.texture
        }
    }
}
