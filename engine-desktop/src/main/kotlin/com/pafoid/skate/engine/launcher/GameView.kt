package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.input.ViewRect
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.RhiCommandList
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import kotlin.math.roundToInt

/**
 * Renders at the window's framebuffer size, as editor Play renders at the viewport's size, so runtime UI keeps its
 * layout and pointer mapping in both hosts. A project with a FIXED aspect
 * ([com.pafoid.skate.engine.project.DisplaySettings]) renders at the [letterbox] rect's size instead, so the camera
 * aspect and the UI screen size follow that rect.
 */
object GameView {
    /** Null keeps [current] (unchanged, or the window is minimised). */
    fun resize(window: Pair<Int, Int>, current: Pair<Int, Int>): Pair<Int, Int>? =
        if (window.first <= 0 || window.second <= 0 || window == current) null else window

    /** [previous] while its size still matches. */
    fun presentRect(width: Int, height: Int, previous: IntRect): IntRect =
        if (previous.width == width && previous.height == height) previous else IntRect(0, 0, width, height)

    /**
     * The largest rect of [aspect] (width / height) centred in [width] x [height], bottom-left origin; the whole area
     * when [aspect] is 0 or less (adaptive) or the area is empty. Never thinner than one pixel.
     */
    fun letterbox(width: Int, height: Int, aspect: Float): IntRect {
        if (aspect <= 0f || width <= 0 || height <= 0) return IntRect(0, 0, maxOf(width, 0), maxOf(height, 0))
        return if (width > height * aspect) {
            val w = (height * aspect).roundToInt().coerceIn(1, width)
            IntRect((width - w) / 2, 0, w, height)
        } else {
            val h = (width / aspect).roundToInt().coerceIn(1, height)
            IntRect(0, (height - h) / 2, width, h)
        }
    }

    /**
     * The FIXED-aspect present ([view] smaller than [window]): the back buffer is cleared to [bars] over the whole
     * [window], then [frame] is blitted into [view] (linear).
     */
    fun presentLetterboxed(
        commands: RhiCommandList,
        frame: RhiRenderTarget,
        window: IntRect,
        view: IntRect,
        bars: ClearValues,
    ) {
        commands.beginPass(null, clear = bars, viewport = window)
        commands.endPass()
        commands.blit(frame, null, dstRect = view, filter = Filter.LINEAR)
    }

    /**
     * [letterbox] for the last area size, so a frame allocates nothing while the window keeps its size. [rect] has a
     * bottom-left origin (blits); [pointerRect] is the same rect from the top-left (pointer coordinates).
     */
    class Letterbox(private val aspect: Float) {
        var area = IntRect(0, 0, 0, 0)
            private set
        var rect = IntRect(0, 0, 0, 0)
            private set
        var pointerRect = ViewRect()
            private set

        /** True when [rect] covers the whole [area]: nothing to clear around it. */
        val fillsArea: Boolean get() = rect == area

        fun update(width: Int, height: Int): Letterbox {
            if (width == area.width && height == area.height) return this
            area = IntRect(0, 0, maxOf(width, 0), maxOf(height, 0))
            rect = letterbox(width, height, aspect)
            val top = area.height - rect.y - rect.height
            pointerRect = ViewRect(rect.x.toFloat(), top.toFloat(), rect.width.toFloat(), rect.height.toFloat())
            return this
        }
    }
}
