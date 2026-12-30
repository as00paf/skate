package com.pafoid.skate.editor.ui.windows.animation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AnimationEditorLayoutTest {
    @Test
    fun AnimationEditorLayout_ALowWindow_GivesTheSheetTheWholeHeight() {
        val docked = AnimationEditorLayout.of(1155f, 220f, previewShown = true)
        assertEquals(PreviewPlacement.BESIDE, docked.placement)
        assertEquals(220f, docked.sheetHeight)
        val panels = docked.sheetWidth + docked.previewWidth + AnimationEditorLayout.INSPECTOR_W
        assertEquals(1155f, panels + 2 * AnimationEditorLayout.GAP, 0.01f)
    }

    @Test
    fun AnimationEditorLayout_AnyHeight_NeverSqueezesTheSheetBelowItsMinimum() {
        for (height in 380..1200 step 10) {
            val layout = AnimationEditorLayout.of(1800f, height.toFloat(), previewShown = true)
            assertEquals(PreviewPlacement.BELOW, layout.placement, "height $height")
            assertTrue(layout.sheetHeight >= AnimationEditorLayout.MIN_SHEET_H, "height $height: ${layout.sheetHeight}")
        }
    }

    @Test
    fun AnimationEditorLayout_AWindowSmallerThanThePanels_KeepsPositiveSizes() {
        for (shown in listOf(true, false)) {
            val layout = AnimationEditorLayout.of(50f, 0f, shown)
            assertTrue(layout.sheetWidth > 0f && layout.sheetHeight > 0f)
        }
    }
}
