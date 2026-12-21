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

class AndroidPlatformHost(
    private val egl: EglBackend,
    private val now: () -> Double = { System.nanoTime() / 1e9 },
    private val hint: FrameHint = FrameHint.None,
) : PlatformHost {

    interface Graphics {
        fun contextLost()

        fun contextRestored()
    }

    @Volatile
    var graphics: Graphics? = null

    @Volatile
    var onClosed: () -> Unit = {}

    var safeArea: UiInsets
        get() = synchronized(displayLock) { safeAreaValue }
        set(value) = synchronized(displayLock) {
            safeAreaValue = value
            displayValue?.safeArea = value
        }

    var dpiScale: Float
        get() = synchronized(displayLock) { dpiScaleValue }
        set(value) = synchronized(displayLock) {
            dpiScaleValue = value
            displayValue?.dpiScale = value
        }

    var display: UiDisplay?
        get() = synchronized(displayLock) { displayValue }
        set(value) = synchronized(displayLock) {
            displayValue = value
            value?.safeArea = safeAreaValue
            value?.dpiScale = dpiScaleValue
        }

    private val displayLock = Any()
    private var safeAreaValue = UiInsets.NONE
    private var dpiScaleValue = 1f
    private var displayValue: UiDisplay? = null

    private val start = now()
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()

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

    private var hasWindowSurface = false
    private var toldForeground = true

    override fun time(): Double = now() - start

    override fun surfaceSize(): SurfaceSize = lock.withLock { SurfaceSize(width, height) }

    override fun pointerAreaSize(): SurfaceSize = surfaceSize()

    override fun requestClose() = signal { closeRequested = true }

    fun attach() {
        if (!egl.hasContext) egl.createContext()
        check(egl.makeCurrent() == EglResult.OK) { "The new GL ES context can't be made current" }
    }

    fun release() {
        if (hasWindowSurface) egl.destroyWindowSurface()
        hasWindowSurface = false
        if (egl.hasContext) egl.destroyContext()
        graphics = null
        display = null
        signal { windowReleased = true }
    }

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

    fun loseContext() = signal { contextLossRequested = true }

    private inline fun signal(change: () -> Unit) = lock.withLock {
        change()
        changed.signalAll()
    }

    override fun run(app: HostApp) {
        attach()
        lock.withLock { running = true }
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
