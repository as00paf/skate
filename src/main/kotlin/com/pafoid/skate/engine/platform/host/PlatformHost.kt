package com.pafoid.skate.engine.platform.host

/**
 * What runs the game on a platform: the frame loop and its clock, the drawing surface, the app's lifecycle and the
 * back button. The desktop's is `DesktopPlatformHost` (a GLFW window). Runtime code reaches the platform through
 * this, not through GLFW.
 */
interface PlatformHost {
    /** Seconds since the host started; never goes back. */
    fun time(): Double

    /** The drawing surface in pixels: what a frame is presented to. */
    fun surfaceSize(): SurfaceSize

    /** The surface in the units pointer positions arrive in (desktop: window coordinates, fewer than pixels on HiDPI). */
    fun pointerAreaSize(): SurfaceSize

    /**
     * Calls [app]'s [HostApp.frame] once per frame until the host closes, with its lifecycle and back button events in
     * between, then [HostApp.closing] while the graphics device still works, and returns once the host is gone.
     */
    fun run(app: HostApp)

    /** Closes the host after the current frame (the pause menu's Quit). */
    fun requestClose()
}

/** The game as a [PlatformHost] drives it. Every call comes on the host's frame thread. */
interface HostApp {
    /** One frame, [dt] seconds after the previous one (0 for the first). */
    fun frame(dt: Float)

    /** The app left the foreground (Android: the activity paused); no frames come until [resumed]. */
    fun paused() {}

    fun resumed() {}

    /** The platform's back button (Android); the desktop has none. */
    fun backPressed() {}

    fun closing() {}
}

data class SurfaceSize(val width: Int, val height: Int)

/** Frame times from a host's clock: [tick] gives the seconds since the previous tick (or since construction). */
class FrameClock(private val now: () -> Double) {
    private var last = now()

    fun tick(): Float {
        val t = now()
        val dt = (t - last).toFloat()
        last = t
        return dt
    }
}
