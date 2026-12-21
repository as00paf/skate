package com.pafoid.skate.editor.ui.windows.viewport

import com.pafoid.skate.editor.settings.AspectPreset
import com.pafoid.skate.editor.settings.ViewportAspect
import com.pafoid.skate.engine.input.ViewRect
import com.pafoid.skate.engine.ui.UiInsets
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ViewportImageLayoutTest {
    @Test
    fun FullscreenRect_FollowsTheWorkAreaAndMapsThePointerFromItsOrigin() {
        val rect = ViewportImageLayout.fullscreenRect(0f, 8f, 1920f, 1072f)
        assertEquals(ViewRect(0f, 8f, 1920f, 1072f), rect)
        assertEquals(960f to 536f, com.pafoid.skate.engine.input.ViewportPointerMapping.local(960f, 544f, rect))
    }

    @Test
    fun ImageRect_Free_IsTheWholePanel() {
        assertEquals(ViewRect(0f, 0f, 1000.5f, 400f), ViewportImageLayout.imageRect(1000.5f, 400f, 0f))
    }

    @Test
    fun ImageRect_PhoneInAWidePanel_IsCentredWithSideBars() {
        val rect = ViewportImageLayout.imageRect(1280f, 720f, AspectPreset.PHONE_9_19_5.ratio)
        assertEquals(ViewRect(474f, 0f, 332f, 720f), rect)
    }

    @Test
    fun ImageRect_SuperwideInATallPanel_IsCentredWithBarsAboveAndBelow() {
        val rect = ViewportImageLayout.imageRect(1280f, 720f, AspectPreset.SUPERWIDE_32_9.ratio)
        assertEquals(ViewRect(0f, 180f, 1280f, 360f), rect)
    }

    @Test
    fun ImageRect_StaysInsideThePanel_ForEveryPreset() {
        listOf(300f to 900f, 1600f to 300f, 801f to 451f).forEach { (w, h) ->
            AspectPreset.entries.forEach { preset ->
                val r = ViewportImageLayout.imageRect(w, h, preset.ratio)
                val inside = r.x >= 0f && r.y >= 0f && r.x + r.width <= w && r.y + r.height <= h
                assertTrue(inside, "$preset in ${w}x$h: $r")
                assertFalse(r.isEmpty)
                if (preset != AspectPreset.FREE) {
                    assertEquals(preset.ratio, r.width / r.height, preset.ratio * 0.02f, "$preset in ${w}x$h")
                }
            }
        }
    }

    @Test
    fun ImageRect_EmptyPanel_IsEmpty() {
        assertTrue(ViewportImageLayout.imageRect(0f, 0f, 16f / 9f).isEmpty)
    }

    @Test
    fun InsetRects_ScaleFramebufferPixelsToTheImage() {
        val image = ViewRect(474f, 30f, 332f, 720f)
        val hiDpi = ViewportImageLayout.insetRects(image, UiInsets(top = 44), dpiScale = 2f)
        assertEquals(listOf(ViewRect(474f, 30f, 332f, 22f)), hiDpi)
        val left = ViewportImageLayout.insetRects(image, UiInsets(left = 44), dpiScale = 1f)
        assertEquals(listOf(ViewRect(474f, 30f, 44f, 720f)), left)
        assertEquals(emptyList<ViewRect>(), ViewportImageLayout.insetRects(image, UiInsets.NONE, 1f))
    }

    @Test
    fun Choices_ProjectEntryOnlyWithAFixedProjectAspect() {
        assertEquals(AspectPreset.entries, AspectPreviewChoices.entries(0f))
        assertEquals(listOf<AspectPreset?>(null) + AspectPreset.entries, AspectPreviewChoices.entries(16f / 9f))
    }

    @Test
    fun Choices_FreeIsTheDefaultOfAnAdaptiveProject() {
        assertTrue(AspectPreviewChoices.isSelected(AspectPreset.FREE, null, 0f))
        assertFalse(AspectPreviewChoices.isSelected(AspectPreset.FREE, null, 16f / 9f))
        assertTrue(AspectPreviewChoices.isSelected(null, null, 16f / 9f))
        val safe = ViewportAspect(AspectPreset.WIDE_16_9, simulateSafeArea = true)
        fun select(entry: AspectPreset, projectAspect: Float) = AspectPreviewChoices.select(safe, entry, projectAspect)
        assertEquals(ViewportAspect(null, true), select(AspectPreset.FREE, 0f), "keeps following the project")
        val free = ViewportAspect(AspectPreset.FREE, true)
        assertEquals(free, select(AspectPreset.FREE, 4f / 3f), "overrides a FIXED project")
        assertEquals(ViewportAspect(AspectPreset.CLASSIC_4_3, true), select(AspectPreset.CLASSIC_4_3, 0f))
    }

    @Test
    fun Choices_RatioTextNamesPresetsOrTwoDecimals() {
        assertEquals("16:9", AspectPreviewChoices.ratioText(16f / 9f))
        assertEquals("1.85", AspectPreviewChoices.ratioText(1.85f))
    }
}
