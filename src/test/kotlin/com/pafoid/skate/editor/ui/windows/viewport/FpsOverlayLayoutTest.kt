package com.pafoid.skate.editor.ui.windows.viewport

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FpsOverlayLayoutTest {
    private val layouts = listOf(
        floatArrayOf(5f, 65f, 1280f, 720f), floatArrayOf(400f, 90f, 300f, 200f),
        floatArrayOf(1600f, 300f, 640f, 360f), floatArrayOf(0f, 0f, 60f, 20f),
    )

    @Test
    fun FpsOverlay_TextIsInsideTheViewportRectAtEveryLayout() {
        for ((x, y, w, h) in layouts) {
            val o = FpsOverlayLayout.origin(x, y, w, h, 56f, 14f, 10f)
            val outline = FpsOverlayLayout.OUTLINE_THICKNESS
            assertTrue(o.x - outline >= x && o.y - outline >= y, "top-left of $x,$y")
            assertTrue(o.x + 56f + outline <= x + w && o.y + 14f + outline <= y + h || w < 60f || h < 20f, "bottom-right of $x,$y")
        }
    }

    @Test
    fun FpsOverlay_OutlineReachesItsThicknessInEveryDirection() {
        val max = FpsOverlayLayout.OUTLINE_OFFSETS.maxOf { maxOf(kotlin.math.abs(it.first), kotlin.math.abs(it.second)) }
        assertEquals(FpsOverlayLayout.OUTLINE_THICKNESS, max)
        assertTrue(FpsOverlayLayout.OUTLINE_OFFSETS.none { it == 0f to 0f })
    }

    @Test
    fun FpsOverlay_SitsPaddedInTheImageCorner() {
        val o = FpsOverlayLayout.origin(400f, 90f, 300f, 200f, 56f, 14f, 10f)
        assertEquals(410f, o.x)
        assertEquals(100f, o.y)
    }
}
