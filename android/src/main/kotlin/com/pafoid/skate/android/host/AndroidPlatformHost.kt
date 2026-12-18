package com.pafoid.skate.android.host

import com.pafoid.skate.engine.platform.host.FrameClock
import com.pafoid.skate.engine.platform.host.HostApp
import com.pafoid.skate.engine.platform.host.PlatformHost
import com.pafoid.skate.engine.platform.host.SurfaceSize
import com.pafoid.skate.engine.ui.UiDisplay
import com.pafoid.skate.engine.ui.UiInsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * The game's [PlatformHost] on Android. The game owns one thread, the frame thread: it calls [attach], builds its
 * graphics device and scene, then [run]s the frame loop. The activity reports its surface, lifecycle and back button
 * from the UI thread; the frame thread acts on them between frames.
 *
 * - No surface or in the background: no frames. Going to the background calls [HostApp.paused]; coming back calls
 *   [HostApp.resumed], and the next frame's time step is 0.
 * - The context is kept across pauses. When the driver loses it anyway, [graphics] hears [Graphics.contextLost], a
 *   new context is made current, then [Graphics.contextRestored] rebuilds the GPU resources.
 * - [surfaceDestroyed] waits until the frame thread let go of the window, as Android requires.
 */
class AndroidPlatformHost(
    private val egl: EglBackend,
    private val now: () -> Double = { System.nanoTime() / 1e9 },
    private val hint: FrameHint = FrameHint.None,
) : PlatformHost {

    /** What the graphics device must do when the GL ES context is replaced. Both calls come on the frame thread. */
    interface Graphics {
        /** The old context is gone: GL names are invalid. */
        fun contextLost()

        /** The new context is current: rebuild every resource. */
        fun contextRestored()
    }

    @Volatile
    var graphics: Graphics? = null

    /** Called on the frame thread once [run] returned and the context is destroyed (the activity finishes). */
    @Volatile
    var onClosed: () -> Unit = {}

    /**
     * Display cutout and system bars, in pixels, that UI should keep clear of. Set by the activity (UI thread), written
     * through to [display].
     */
    var safeArea: UiInsets
        get() = synchronized(displayLock) { safeAreaValue }
        set(value) = synchronized(displayLock) {
            safeAreaValue = value
            displayValue?.safeArea = value
        }

    /**
     * Display density (1 at 160 dpi) for `CONSTANT_PHYSICAL` canvases. Set by the activity, written through to
     * [display].
     */
    var dpiScale: Float
        get() = synchronized(displayLock) { dpiScaleValue }
        set(value) = synchronized(displayLock) {
            dpiScaleValue = value
            displayValue?.dpiScale = value
        }

    /**
     * The engine's UI display (`Engine.uiDisplay`), set by the game once its engine exists: it gets the current
     * [safeArea] and [dpiScale] at once, and every later change. Forgotten when the game closes.
     */
    var display: UiDisplay?
        get() = synchronized(displayLock) { displayValue }
        set(value) = synchronized(displayLock) {
            displayValue = value
            value?.safeArea = safeAreaValue
            value?.dpiScale = dpiScaleValue
        }

    // The activity writes the values on the UI thread, the game sets the display on the frame thread
    private val displayLock = Any()
    private var safeAreaValue = UiInsets.NONE
    private var dpiScaleValue = 1f
    private var displayValue: UiDisplay? = null

    private val start = now()
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()

    // Written by the UI thread, read by the frame thread, both under [lock]
    private var window: Any? = null
    private var windowChanged = false
    private var width = 0
    private var height = 0
    private var foreground = true
    private var backPresses = 0
    private var closeRequested = false
    private var contextLossRequested = false
    private var windowReleased = true
    private var running = false

    // Frame thread only
    private var hasWindowSurface = false
    private var toldForeground = true

    override fun time(): Double = now() - start

    override fun surfaceSize(): SurfaceSize = lock.withLock { SurfaceSize(width, height) }

    /** Touch positions arrive in surface pixels. */
    override fun pointerAreaSize(): SurfaceSize = surfaceSize()

    override fun requestClose() = signal { closeRequested = true }

    /** On the frame thread: a context is current (on a pbuffer until a window comes), so the game can build its device. */
    fun attach() {
        if (!egl.hasContext) egl.createContext()
        check(egl.makeCurrent() == EglResult.OK) { "The new GL ES context can't be made current" }
    }

    /**
     * On the frame thread, once the game has returned: destroys what [run] did not, the window surface and the context
     * of a game that failed before its frame loop, and forgets [graphics] and [display]. Nothing to do after [run].
     */
    fun release() {
        if (hasWindowSurface) egl.destroyWindowSurface()
        hasWindowSurface = false
        if (egl.hasContext) egl.destroyContext()
        graphics = null
        display = null
        signal { windowReleased = true }
    }

    // UI thread

    fun surfaceCreated(window: Any, width: Int, height: Int) = signal {
        this.window = window
        this.width = width
        this.height = height
        windowChanged = true
        windowReleased = false
    }

    fun surfaceChanged(width: Int, height: Int) = signal {
        this.width = width
        this.height = height
    }

    /**
     * Returns once the frame thread released the window, or after [timeoutMillis] while it is busy (loading); true
     * when released. Not released, the frame thread finds the surface lost at its next swap.
     */
    fun surfaceDestroyed(timeoutMillis: Long = 2_000): Boolean = lock.withLock {
        window = null
        windowChanged = true
        changed.signalAll()
        if (!running) return true
        var nanos = TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        while (!windowReleased && nanos > 0) nanos = changed.awaitNanos(nanos)
        windowReleased
    }

    fun paused() = signal { foreground = false }

    fun resumed() = signal { foreground = true }

    fun backPressed() = signal { backPresses++ }

    /** Replaces the context as if the driver lost it (tests, and a device whose EGL says so). */
    fun loseContext() = signal { contextLossRequested = true }

    private inline fun signal(change: () -> Unit) = lock.withLock {
        change()
        changed.signalAll()
    }

    // Frame thread

    override fun run(app: HostApp) {
        attach()
        lock.withLock { running = true }
        // Null until the first frame, which has no time step; again after a resume
        var clock: FrameClock? = null
        hint.begin()
        try {
            while (true) {
                val events = nextEvents()
                if (events.close) break
                if (events.windowChanged) switchWindow(events.window)
                if (events.foreground != toldForeground) {
                    toldForeground = events.foreground
                    if (events.foreground) {
                        app.resumed()
                        clock = null
                    } else {
                        app.paused()
                    }
                }
                repeat(events.backPresses) { app.backPressed() }
                if (events.loseContext) replaceContext(events.window)
                if (events.foreground && hasWindowSurface) {
                    if (makeCurrent(events.window)) {
                        val dt = clock?.tick() ?: 0f
                        if (clock == null) clock = FrameClock(now)
                        val workStart = System.nanoTime()
                        app.frame(dt)
                        hint.frameDone(System.nanoTime() - workStart)
                        present(events.window)
                    }
                }
            }
        } finally {
            hint.end()
            close(app)
        }
    }

    private class Events(
        val close: Boolean,
        val window: Any?,
        val windowChanged: Boolean,
        val foreground: Boolean,
        val backPresses: Int,
        val loseContext: Boolean,
    )

    /** Waits while there is nothing to draw and nothing to hear. */
    private fun nextEvents(): Events = lock.withLock {
        while (!closeRequested && !windowChanged && backPresses == 0 && !contextLossRequested &&
            foreground == toldForeground && !(foreground && hasWindowSurface)
        ) {
            changed.await()
        }
        Events(closeRequested, window, windowChanged, foreground, backPresses, contextLossRequested).also {
            windowChanged = false
            backPresses = 0
            contextLossRequested = false
        }
    }

    private fun switchWindow(window: Any?) {
        if (hasWindowSurface) egl.destroyWindowSurface()
        hasWindowSurface = window != null && egl.createWindowSurface(window)
        egl.makeCurrent()
        if (window == null) signal { windowReleased = true }
    }

    private fun makeCurrent(window: Any?): Boolean = when (egl.makeCurrent()) {
        EglResult.OK -> true
        EglResult.CONTEXT_LOST -> false.also { replaceContext(window) }
        EglResult.SURFACE_LOST -> false.also { dropWindowSurface() }
    }

    private fun present(window: Any?) {
        when (egl.swap()) {
            EglResult.OK -> Unit
            EglResult.CONTEXT_LOST -> replaceContext(window)
            EglResult.SURFACE_LOST -> dropWindowSurface()
        }
    }

    /** The window is gone before the UI thread said so: wait for its next surface. */
    private fun dropWindowSurface() {
        egl.destroyWindowSurface()
        hasWindowSurface = false
        egl.makeCurrent()
    }

    private fun replaceContext(window: Any?) {
        graphics?.contextLost()
        egl.destroyContext()
        egl.createContext()
        hasWindowSurface = window != null && egl.createWindowSurface(window)
        check(egl.makeCurrent() == EglResult.OK) { "The new GL ES context can't be made current" }
        graphics?.contextRestored()
    }

    private fun close(app: HostApp) {
        try {
            if (egl.hasContext && egl.makeCurrent() == EglResult.OK) app.closing()
        } finally {
            if (hasWindowSurface) egl.destroyWindowSurface()
            hasWindowSurface = false
            egl.destroyContext()
            // The device answered context losses; it is closed now, with its retained copies
            graphics = null
            display = null
            signal {
                running = false
                windowReleased = true
            }
            onClosed()
        }
    }
}
