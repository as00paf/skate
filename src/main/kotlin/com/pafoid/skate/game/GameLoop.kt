package com.pafoid.skate.game

import com.pafoid.skate.engine.platform.host.HostApp
import com.pafoid.skate.engine.platform.host.PlatformHost

/**
 * The exported game's frame (ECS-50), driven by a [PlatformHost]: the same on the desktop and, with AND-2, Android.
 * Each frame maps pointers to the host's pointer area, keeps the scene framebuffer at the surface's pixel size
 * ([GameView], GUI-12), updates the engine and presents. The back button toggles the pause menu, as Escape does; going
 * to the background opens it, so the game waits there on return.
 */
class GameLoop(private val host: PlatformHost, private val target: Target) : HostApp {
    /** What the loop drives: the engine and the game's present step. */
    interface Target {
        /** Pointer positions arrive in a [width] x [height] area (the input view rect). */
        fun setPointerArea(width: Int, height: Int)

        fun framebufferSize(): Pair<Int, Int>

        fun resizeFramebuffer(width: Int, height: Int)

        fun update(dt: Float)

        /** Shows the frame on the surface. */
        fun present()

        /** After the frame is presented (frame rate limiter). */
        fun frameDone()

        var pauseMenuOpen: Boolean

        /** Releases the engine; the graphics device is still alive. */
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
