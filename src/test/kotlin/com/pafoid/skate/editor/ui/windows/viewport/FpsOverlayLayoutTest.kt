package com.pafoid.skate.editor.ui.windows.viewport

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Test

class FpsOverlayLayoutTest {
    private val image = floatArrayOf(10f, 80f, 800f, 450f)

    private fun panel(toolbarEnd: Float) =
        FpsOverlayLayout.panel(floatArrayOf(toolbarEnd, 40f, 820f, 70f), image, 100f, 14f, 10f)

    @Test
    fun Panel_StaysAboveTheImageAtTheEndOfTheToolbar() {
        assertArrayEquals(floatArrayOf(694f, 44f, 810f, 66f), panel(toolbarEnd = 684f))
    }

    @Test
    fun Panel_GoesToTheBottomLeftOfTheImageWhenTheToolbarLeavesNoRoom() {
        assertArrayEquals(floatArrayOf(20f, 498f, 136f, 520f), panel(toolbarEnd = 685f))
    }
}
