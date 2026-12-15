package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.platform.host.HostApp
import com.pafoid.skate.engine.platform.host.PlatformHost

/** The back button toggles the pause menu, as Escape does; going to the background opens it. */
class GameLoop(private val host: PlatformHost, private val target: Target) : HostApp {
    interface Target {
        /** The input view rect. */
        fun setPointerArea(width: Int, height: Int)

        fun framebufferSize(): Pair<Int, Int>

        fun resizeFramebuffer(width: Int, height: Int)

        fun update(dt: Float)

        fun present()

        /** Frame rate limiter. */
        fun frameDone()

        var pauseMenuOpen: Boolean

        /** The graphics device is still alive. */
        fun shutdown()
    }

    override fun frame(dt: Float) {
        val pointer = host.pointerAreaSize()
        target.setPointerArea(pointer.width, pointer.height)
        val surface = host.surfaceSize()
        GameView.resize(surface.width to surface.height, target.framebufferSize())?.let { (w, h) -> target.resizeFramebuffer(w, h) }
        target.update(dt)
        target.present()
        target.frameDone()
    }

    override fun backPressed() {
        target.pauseMenuOpen = !target.pauseMenuOpen
    }

    override fun paused() {
        target.pauseMenuOpen = true
    }

    override fun closing() = target.shutdown()
}
