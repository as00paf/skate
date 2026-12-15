package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.render.rhi.IntRect

/**
 * Renders at the window's framebuffer size, as editor Play renders at the viewport's size, so runtime UI keeps its
 * layout and pointer mapping in both hosts.
 */
object GameView {
    /** Null keeps [current] (unchanged, or the window is minimised). */
    fun resize(window: Pair<Int, Int>, current: Pair<Int, Int>): Pair<Int, Int>? =
        if (window.first <= 0 || window.second <= 0 || window == current) null else window

    /** [previous] while its size still matches. */
    fun presentRect(width: Int, height: Int, previous: IntRect): IntRect =
        if (previous.width == width && previous.height == height) previous else IntRect(0, 0, width, height)
}
