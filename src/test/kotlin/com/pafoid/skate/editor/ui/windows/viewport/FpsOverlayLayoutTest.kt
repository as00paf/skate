package com.pafoid.skate.editor.ui.windows.viewport

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FpsOverlayLayoutTest {
    private val layouts = listOf(
        floatArrayOf(5f, 65f, 1280f, 720f), floatArrayOf(400f, 90f, 300f, 200f),
        floatArrayOf(1600f, 300f, 640f, 360f), floatArrayOf(0f, 0f, 120f, 30f),
    )
    private val textW = 104f
    private val textH = 16f

    @Test
    fun FpsOverlay_PanelIsInsideTheImageAtEveryLayout() {
        for ((x, y, w, h) in layouts) {
            val (minX, minY, maxX, maxY) = FpsOverlayLayout.panel(x, y, w, h, textW, textH, 10f)
            assertTrue(minX >= x && minY >= y, "top-left of $x,$y")
            assertTrue(maxX <= x + w && maxY <= y + h, "bottom-right of $x,$y")
        }
    }

    @Test
    fun FpsOverlay_PanelSitsPaddedInTheImageCornerAndWrapsTheText() {
        val (minX, minY, maxX, maxY) = FpsOverlayLayout.panel(400f, 90f, 300f, 200f, textW, textH, 10f)
        assertEquals(410f, minX)
        assertEquals(100f, minY)
        assertEquals(textW + 2f * FpsOverlayLayout.INNER_PADDING_X, maxX - minX)
        assertEquals(textH + 2f * FpsOverlayLayout.INNER_PADDING_Y, maxY - minY)
    }

    @Test
    fun FpsOverlay_TextMeetsWcagAaaContrastOverBrightAndDarkScenes() {
        val backgrounds = mapOf(
            "white" to floatArrayOf(1f, 1f, 1f), "sky" to floatArrayOf(0.53f, 0.81f, 0.98f),
            "grass" to floatArrayOf(0.35f, 0.6f, 0.45f), "gray" to floatArrayOf(0.5f, 0.5f, 0.5f),
            "black" to floatArrayOf(0f, 0f, 0f),
        )
        for ((name, bg) in backgrounds) {
            val ratio = FpsOverlayLayout.contrastOver(bg)
            assertTrue(ratio >= 7.0, "contrast over $name is $ratio")
        }
    }

    @Test
    fun FpsOverlay_TextIsWhiteAndPanelIsDarkTranslucent() {
        assertTrue(FpsOverlayLayout.TEXT_COLOR.all { it == 1f })
        assertTrue(FpsOverlayLayout.PANEL_COLOR.take(3).all { it < 0.15f })
        assertTrue(FpsOverlayLayout.PANEL_COLOR[3] in 0.6f..0.9f)
    }

    @Test
    fun FpsOverlay_FrameTimeIsTheInverseOfFps() {
        assertEquals(16.666f, FpsOverlayLayout.frameMs(60f), 0.01f)
        assertEquals(0f, FpsOverlayLayout.frameMs(0f))
    }

    private fun format(key: String, args: Array<out Any>) = "$key:" + args.joinToString(",") { if (it is Float) "%.1f".format(java.util.Locale.ROOT, it) else "$it" }

    @Test
    fun FpsOverlay_TextShowsOnlyTheEnabledParts() {
        assertEquals("lbl.viewport.fps:60,16.7", FpsOverlayLayout.text(60f, true, true, ::format))
        assertEquals("lbl.viewport.fps_only:60", FpsOverlayLayout.text(60f, true, false, ::format))
        assertEquals("lbl.viewport.frame_ms:16.7", FpsOverlayLayout.text(60f, false, true, ::format))
    }

    @Test
    fun FpsOverlay_BothHiddenDrawsNoPanel() {
        assertEquals(null, FpsOverlayLayout.text(60f, false, false, ::format))
    }
}
