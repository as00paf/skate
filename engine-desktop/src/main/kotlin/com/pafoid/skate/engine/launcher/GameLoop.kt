package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.input.ViewRect
import com.pafoid.skate.engine.platform.host.HostApp
import com.pafoid.skate.engine.platform.host.PlatformHost
import com.pafoid.skate.engine.project.DisplaySettings
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.ui.PauseSource

/**
 * The back button toggles the pause menu, as Escape does; going to the background opens it. Each request to pause also
 * reaches [Target.pauseRequested], so a game without the stock menu hears it. With a FIXED [display] aspect the
 * framebuffer, the pointer rect and the present rect are the letterbox rect ([GameView.letterbox]).
 */
class GameLoop(
    private val host: PlatformHost,
    private val target: Target,
    display: DisplaySettings = DisplaySettings(),
) : HostApp {
    interface Target {
        /** The input view rect. */
        fun setPointerArea(width: Int, height: Int)

        /** The input view rect inside the pointer area (top-left origin): the letterbox rect with a FIXED aspect. */
        fun setPointerRect(rect: ViewRect) = setPointerArea(rect.width.toInt(), rect.height.toInt())

        fun framebufferSize(): Pair<Int, Int>

        fun resizeFramebuffer(width: Int, height: Int)

        fun update(dt: Float)

        fun present()

        /**
         * [window] is the whole back buffer, [view] the rect the game goes in (bottom-left origin); they differ only
         * with a FIXED aspect, where the rest of [window] shows the bar colour.
         */
        fun present(window: IntRect, view: IntRect) = present()

        /** Frame rate limiter. */
        fun frameDone()

        var pauseMenuOpen: Boolean

        fun pauseRequested(source: PauseSource) {}

        /** The graphics device is still alive. */
        fun shutdown()
    }

    private val pointerView = GameView.Letterbox(display.lockedAspect)
    private val surfaceView = GameView.Letterbox(display.lockedAspect)

    override fun frame(dt: Float) {
        val pointer = host.pointerAreaSize()
        target.setPointerRect(pointerView.update(pointer.width, pointer.height).pointerRect)
        val surface = host.surfaceSize()
        val view = surfaceView.update(surface.width, surface.height).rect
        GameView.resize(view.width to view.height, target.framebufferSize())
            ?.let { (w, h) -> target.resizeFramebuffer(w, h) }
        target.update(dt)
        target.present(surfaceView.area, view)
        target.frameDone()
    }

    override fun backPressed() {
        val open = !target.pauseMenuOpen
        if (open) target.pauseRequested(PauseSource.BACK)
        target.pauseMenuOpen = open
    }

    override fun paused() {
        if (!target.pauseMenuOpen) target.pauseRequested(PauseSource.BACKGROUND)
        target.pauseMenuOpen = true
    }

    override fun closing() = target.shutdown()
}
