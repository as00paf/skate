package com.pafoid.skate.editor.ui.windows.viewport

object FpsOverlayLayout {
    const val INNER_PADDING_X = 8f
    const val INNER_PADDING_Y = 4f
    const val ROUNDING = 4f

    val PANEL_COLOR = floatArrayOf(0.06f, 0.06f, 0.07f, 0.75f)

    val TEXT_COLOR = floatArrayOf(1f, 1f, 1f, 1f)

    fun text(fps: Float, showFps: Boolean, showFrameTime: Boolean, format: (String, Array<out Any>) -> String): String? = when {
        showFps && showFrameTime -> format("lbl.viewport.fps", arrayOf(fps.toInt(), frameMs(fps)))
        showFps -> format("lbl.viewport.fps_only", arrayOf(fps.toInt()))
        showFrameTime -> format("lbl.viewport.frame_ms", arrayOf(frameMs(fps)))
        else -> null
    }

    fun frameMs(fps: Float): Float = if (fps > 0f) 1000f / fps else 0f

    fun panel(imageX: Float, imageY: Float, imageW: Float, imageH: Float, textW: Float, textH: Float, padding: Float): FloatArray {
        val w = textW + 2f * INNER_PADDING_X
        val h = textH + 2f * INNER_PADDING_Y
        val x = (imageX + padding).coerceAtMost(imageX + imageW - w).coerceAtLeast(imageX)
        val y = (imageY + padding).coerceAtMost(imageY + imageH - h).coerceAtLeast(imageY)
        return floatArrayOf(x, y, x + w, y + h)
    }

    fun contrastOver(background: FloatArray): Double {
        val a = PANEL_COLOR[3]
        val composite = FloatArray(3) { PANEL_COLOR[it] * a + background[it] * (1f - a) }
        val l1 = luminance(TEXT_COLOR)
        val l2 = luminance(composite)
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    private fun luminance(c: FloatArray): Double {
        fun lin(v: Float): Double = if (v <= 0.04045f) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        return 0.2126 * lin(c[0]) + 0.7152 * lin(c[1]) + 0.0722 * lin(c[2])
    }
}
