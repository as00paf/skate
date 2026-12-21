package com.pafoid.skate.editor.ui.windows.viewport

import com.pafoid.skate.engine.input.ViewRect
import com.pafoid.skate.engine.launcher.GameView
import com.pafoid.skate.engine.ui.UiInsets

/** Where the game image sits in the viewport panel under an aspect preview. */
object ViewportImageLayout {
    /**
     * The image rect in [panelWidth] x [panelHeight] (logical pixels, top-left origin, relative to the panel): the
     * whole panel for [aspect] 0, else the game's letterbox rect, centred with bars on two sides.
     */
    fun imageRect(panelWidth: Float, panelHeight: Float, aspect: Float): ViewRect {
        if (aspect <= 0f || panelWidth < 1f || panelHeight < 1f) {
            return ViewRect(0f, 0f, panelWidth.coerceAtLeast(0f), panelHeight.coerceAtLeast(0f))
        }
        val height = panelHeight.toInt()
        val rect = GameView.letterbox(panelWidth.toInt(), height, aspect)
        val top = height - rect.y - rect.height
        return ViewRect(rect.x.toFloat(), top.toFloat(), rect.width.toFloat(), rect.height.toFloat())
    }

    /** The image rect in desktop coordinates when the viewport fills the work area: no bars, whatever the preview. */
    fun fullscreenRect(screenX: Float, screenY: Float, width: Float, height: Float): ViewRect =
        ViewRect(screenX, screenY, width.coerceAtLeast(0f), height.coerceAtLeast(0f))

    /** [safe] (framebuffer pixels) as logical-pixel rects of [image] it covers, for the notch overlay. */
    fun insetRects(image: ViewRect, safe: UiInsets, dpiScale: Float): List<ViewRect> {
        if (safe == UiInsets.NONE || image.isEmpty) return emptyList()
        val k = 1f / dpiScale
        val top = safe.top * k
        val bottom = safe.bottom * k
        val left = safe.left * k
        val right = safe.right * k
        return listOfNotNull(
            ViewRect(image.x, image.y, image.width, top).takeIf { safe.top > 0 },
            ViewRect(image.x, image.y + image.height - bottom, image.width, bottom).takeIf { safe.bottom > 0 },
            ViewRect(image.x, image.y, left, image.height).takeIf { safe.left > 0 },
            ViewRect(image.x + image.width - right, image.y, right, image.height).takeIf { safe.right > 0 },
        )
    }
}
