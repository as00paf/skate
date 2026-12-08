package com.pafoid.skate.engine.render.lod

import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.terrain.TerrainLod
import com.pafoid.skate.engine.render.water.WaterLod
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** REN-76: the project-wide LOD setting changes terrain and water LOD choice, with quality-tier defaults. */
class LodSettingsTest {
    private var tier = PostProcessQuality.MEDIUM

    @AfterEach
    fun tearDown() {
        LodSettings.reset()
        LodSettings.quality = { com.pafoid.skate.engine.render.post.PostProcessConfig.shared.quality }
    }

    private val scale = ScreenErrorLod.projectionScale(1080, 60f) // ≈ 935 px per metre at 1 m
    private val terrainErrors = floatArrayOf(0f, 0.1f, 0.3f, 0.8f, 2f)

    @Test
    fun tiers_HaveDefaults_AndOverridesWin() {
        LodSettings.quality = { tier }
        assertEquals(LodSettings.Values(1f, 0), LodSettings.current(), "Medium keeps the 2 px threshold")
        tier = PostProcessQuality.LOW
        assertEquals(2f, LodSettings.current().pixelErrorScale, "Low doubles it")
        tier = PostProcessQuality.ULTRA
        assertEquals(0.75f, LodSettings.current().pixelErrorScale)

        LodSettings.pixelErrorScale = 3f
        LodSettings.bias = 1
        assertEquals(LodSettings.Values(3f, 1), LodSettings.current(), "the editor's values override the tier")
        LodSettings.pixelErrorScale = 100f
        assertEquals(LodSettings.MAX_SCALE, LodSettings.current().pixelErrorScale)
        LodSettings.pixelErrorScale = Float.NaN
        assertEquals(0.75f, LodSettings.current().pixelErrorScale, "a broken value falls back to the tier")
        LodSettings.reset()
        assertEquals(LodSettings.Values(0.75f, 0), LodSettings.current())
    }

    @Test
    fun terrain_ALargerErrorScaleCoarsensSooner_AndHysteresisScalesWithIt() {
        // 200 m: level 1 (0.1 m ≈ 0.47 px) and level 2 (≈ 1.4 px) pass 2 px; level 3 (≈ 3.7 px) does not
        assertEquals(2, TerrainLod.select(terrainErrors, 200f, scale, pixelErrorScale = 1f))
        assertEquals(3, TerrainLod.select(terrainErrors, 200f, scale, pixelErrorScale = 2f), "4 px allows level 3")
        assertEquals(1, TerrainLod.select(terrainErrors, 200f, scale, pixelErrorScale = 0.5f), "1 px keeps level 1")

        // Level 3 at ≈ 3.7 px: under 4 px, but the scaled hysteresis (1 px) wants it under 3 px before going coarser
        assertEquals(2, TerrainLod.select(terrainErrors, 200f, scale, previous = 2, pixelErrorScale = 2f))

        // The default reads LodSettings
        LodSettings.pixelErrorScale = 2f
        assertEquals(3, TerrainLod.select(terrainErrors, 200f, scale))
    }

    @Test
    fun water_ScaleAndBiasChangeTheLevel_ClampedToTheLevelsThatExist() {
        val errors = WaterLod.errors(quadSize = 1f, totalAmplitude = 0.5f)
        val base = WaterLod.select(errors, 400f, scale, LodSettings.Values(1f, 0))
        assertTrue(base in 1 until errors.size - 1, "a middle level at 400 m: $base of ${errors.size}")
        assertTrue(WaterLod.select(errors, 400f, scale, LodSettings.Values(4f, 0)) > base, "coarser with a larger scale")
        assertTrue(WaterLod.select(errors, 400f, scale, LodSettings.Values(0.25f, 0)) < base, "finer with a smaller one")
        assertEquals(base + 1, WaterLod.select(errors, 400f, scale, LodSettings.Values(1f, 1)))
        assertEquals(base - 1, WaterLod.select(errors, 400f, scale, LodSettings.Values(1f, -1)))
        assertEquals(errors.size - 1, WaterLod.select(errors, 400f, scale, LodSettings.Values(1f, 99)), "clamped to the coarsest")
        assertEquals(0, WaterLod.select(errors, 400f, scale, LodSettings.Values(1f, -99)), "clamped to the finest")

        // The default reads LodSettings
        LodSettings.bias = 1
        assertEquals(base + 1, WaterLod.select(errors, 400f, scale))
    }

    @Test
    fun biased_Clamps() {
        assertEquals(4, LodSettings.biased(3, 5, 5))
        assertEquals(0, LodSettings.biased(1, -3, 5))
        assertEquals(0, LodSettings.biased(0, 1, 1))
    }
}
