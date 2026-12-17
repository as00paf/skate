package com.pafoid.skate.engine.render.shadow

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ShadowBudgetTest {
    @Test
    fun unlimited_keepsEveryLevelAsItIs() {
        val b = ShadowBudget.UNLIMITED
        for (level in ShadowQualityLevel.entries) {
            assertEquals(level.cascadeResolution, b.cascadeResolution(level))
            assertEquals(level.localResolution, b.localResolution(level))
            assertEquals(level.localLayers, b.localLayers(level))
        }
        assertEquals(50f, b.distance(50f))
    }

    @Test
    fun caps_lowerTheLevel_andNeverRaiseIt() {
        val b = ShadowBudget(maxCascadeResolution = 512, maxLocalResolution = 2048, maxLocalLayers = 1,
            maxDistance = 30f)
        assertEquals(512, b.cascadeResolution(ShadowQualityLevel.LOW))
        assertEquals(ShadowQualityLevel.LOW.localResolution, b.localResolution(ShadowQualityLevel.LOW),
            "a higher cap keeps the level")
        assertEquals(1, b.localLayers(ShadowQualityLevel.HIGH))
        assertEquals(30f, b.distance(50f))
        assertEquals(20f, b.distance(20f), "a shorter light distance wins")
    }

    @Test
    fun brokenCaps_areClamped() {
        val b = ShadowBudget(maxCascadeResolution = 0, maxLocalResolution = -1, maxLocalLayers = -3,
            maxDistance = Float.NaN)
        assertEquals(ShadowBudget.MIN_RESOLUTION, b.cascadeResolution(ShadowQualityLevel.HIGH))
        assertEquals(ShadowBudget.MIN_RESOLUTION, b.localResolution(ShadowQualityLevel.HIGH))
        assertEquals(0, b.localLayers(ShadowQualityLevel.HIGH))
        assertEquals(50f, b.distance(50f))
        assertEquals(50f, ShadowBudget(maxDistance = 0f).distance(50f))
    }
}
