package com.pafoid.skate.engine.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Fitting the reference size to any screen ratio, and the root area a canvas lays out in. */
class UiCanvasScalerTest {

    private fun canvas(mode: UiScaleMode = UiScaleMode.SCALE_WITH_SCREEN, match: UiScreenMatch) =
        UICanvasComponent(scaleMode = mode).apply { screenMatch = match }

    private fun scale(w: Float, h: Float, match: UiScreenMatch) = UiCanvasScaler.scale(canvas(match = match), w, h)

    @Test
    fun Blend_IsTheDefault_AndKeepsTheLogBlend() {
        val legacy = UiCanvasScaler.scale(UiScaleMode.SCALE_WITH_SCREEN, 1920f, 1080f, 3840f, 540f, 0.5f)
        assertEquals(1f, legacy, 1e-5f)
        assertEquals(legacy, scale(3840f, 540f, UiScreenMatch.BLEND), 1e-6f)
        assertEquals(UiScreenMatch.BLEND, UICanvasComponent().screenMatch)
    }

    @Test
    fun Expand_TakesTheSmallerRatio_SoTheReferenceAlwaysFits() {
        val screens = listOf(
            1080f to 1920f, 1170f to 2532f, 5120f to 1440f, 2560f to 1080f, 1024f to 768f, 1920f to 1080f,
        )
        for ((w, h) in screens) {
            val s = scale(w, h, UiScreenMatch.EXPAND)
            assertTrue(1920f * s <= w + 0.01f && 1080f * s <= h + 0.01f, "reference fits ${w}x$h")
            assertTrue(1920f * s >= w - 0.01f || 1080f * s >= h - 0.01f, "and touches one edge at ${w}x$h")
        }
        assertEquals(1080f / 1920f, scale(1080f, 1920f, UiScreenMatch.EXPAND), 1e-5f)
    }

    @Test
    fun Shrink_TakesTheLargerRatio_SoTheReferenceCoversTheScreen() {
        assertEquals(5120f / 1920f, scale(5120f, 1440f, UiScreenMatch.SHRINK), 1e-5f)
        assertEquals(1920f / 1080f, scale(1080f, 1920f, UiScreenMatch.SHRINK), 1e-5f)
    }

    @Test
    fun ScreenMatch_DoesNotAffectTheConstantModes() {
        for (m in UiScreenMatch.entries) {
            assertEquals(1f, UiCanvasScaler.scale(canvas(UiScaleMode.CONSTANT_PIXEL, m), 800f, 2000f))
            assertEquals(2f, UiCanvasScaler.scale(canvas(UiScaleMode.CONSTANT_PHYSICAL, m), 800f, 2000f, dpiScale = 2f))
        }
    }

    @Test
    fun RootArea_IsTheWholeScreen_WithoutInsetsOrBounds() {
        assertEquals(UiRectF(0f, 0f, 1920f, 1080f), UiCanvasScaler.rootArea(1920f, 1080f))
    }

    @Test
    fun RootArea_RemovesTheSafeInsets() {
        val area = UiCanvasScaler.rootArea(2532f, 1170f, UiInsets(left = 132, top = 0, right = 132, bottom = 63))
        assertEquals(UiRectF(132f, 0f, 2268f, 1107f), area)
    }

    @Test
    fun RootArea_MaxAspect_CentresANarrowerRoot_OnUltrawide() {
        val area = UiCanvasScaler.rootArea(5120f, 1440f, maxAspect = 21f / 9f)
        assertEquals(1440f * 21f / 9f, area.w, 0.01f)
        assertEquals(1440f, area.h)
        assertEquals((5120f - area.w) / 2f, area.x, 0.01f)
        assertEquals(0f, area.y)
        // A screen narrower than the bound keeps its full width
        assertEquals(UiRectF(0f, 0f, 1920f, 1080f), UiCanvasScaler.rootArea(1920f, 1080f, maxAspect = 21f / 9f))
    }

    @Test
    fun RootArea_MinAspect_CentresAShorterRoot_OnTallScreens() {
        val area = UiCanvasScaler.rootArea(1080f, 1920f, minAspect = 3f / 4f)
        assertEquals(1080f, area.w)
        assertEquals(1440f, area.h, 0.01f)
        assertEquals(240f, area.y, 0.01f)
    }

    @Test
    fun RootArea_AppliesTheBoundsInsideTheSafeArea() {
        val area = UiCanvasScaler.rootArea(3000f, 1000f, UiInsets(left = 200), maxAspect = 2f)
        assertEquals(2000f, area.w, 0.01f)
        assertEquals(200f + (2800f - 2000f) / 2f, area.x, 0.01f)
    }

    @Test
    fun RootArea_NeverGoesNegative_WhenInsetsExceedTheScreen() {
        val area = UiCanvasScaler.rootArea(100f, 100f, UiInsets(left = 80, right = 80), maxAspect = 2f)
        assertEquals(0f, area.w)
    }
}
