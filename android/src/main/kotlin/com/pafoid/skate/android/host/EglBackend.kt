package com.pafoid.skate.android.host

/**
 * The EGL calls [AndroidPlatformHost] makes, all on its frame thread. Android's is [AndroidEgl]; the host's loop is
 * unit-tested over a fake. A window is an `android.view.Surface` on a device.
 */
interface EglBackend {
    val hasContext: Boolean

    /** A new GL ES 3 context, and the display and config it needs. Current on a 1x1 pbuffer until a window comes. */
    fun createContext()

    /** Draws into [window] from now on. False when the window can't take a surface (it is already gone). */
    fun createWindowSurface(window: Any): Boolean

    /** Back to the pbuffer: the window is released. */
    fun destroyWindowSurface()

    /** Makes the context current on the window surface, or on the pbuffer when there is none. */
    fun makeCurrent(): EglResult

    /** Presents the frame drawn into the window surface. */
    fun swap(): EglResult

    /** Destroys the context, its surfaces and the display connection. */
    fun destroyContext()
}

enum class EglResult {
    OK,

    /** The context is gone (EGL_CONTEXT_LOST): every GL object with it. */
    CONTEXT_LOST,

    /** The window surface is unusable (the window went away before the host heard of it). */
    SURFACE_LOST,
}
