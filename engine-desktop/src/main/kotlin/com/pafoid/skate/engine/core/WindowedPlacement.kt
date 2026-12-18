package com.pafoid.skate.engine.core

/** A rectangle in screen coordinates. */
data class ScreenRect(val x: Int, val y: Int, val width: Int, val height: Int) {
    /** Edges included, as the monitor search has always matched. */
    fun contains(px: Int, py: Int): Boolean = px in x..x + width && py in y..y + height
}

/** Decoration thickness around a window's client area (`glfwGetWindowFrameSize`). */
data class FrameInsets(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    companion object {
        val NONE = FrameInsets(0, 0, 0, 0)
    }
}

/**
 * Where a framed window goes when it leaves fullscreen: the client area keeps the wanted size (the project's
 * resolution or the last windowed size), shrunk only so the whole window, frame included, fits [workArea]; the
 * window is centred in the work area. Returns the client rect (what `glfwSetWindowPos` / `glfwSetWindowSize` take).
 */
object WindowedPlacement {
    fun place(
        workArea: ScreenRect,
        clientWidth: Int,
        clientHeight: Int,
        frame: FrameInsets = FrameInsets.NONE,
    ): ScreenRect {
        val frameW = frame.left + frame.right
        val frameH = frame.top + frame.bottom
        val width = clientWidth.coerceAtMost(workArea.width - frameW).coerceAtLeast(1)
        val height = clientHeight.coerceAtMost(workArea.height - frameH).coerceAtLeast(1)
        val outerX = workArea.x + (workArea.width - (width + frameW)) / 2
        val outerY = workArea.y + (workArea.height - (height + frameH)) / 2
        return ScreenRect(outerX + frame.left, outerY + frame.top, width, height)
    }
}
