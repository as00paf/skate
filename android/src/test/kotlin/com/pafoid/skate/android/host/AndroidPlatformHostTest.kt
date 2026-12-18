package com.pafoid.skate.android.host

import com.pafoid.skate.engine.launcher.GameLoop
import com.pafoid.skate.engine.platform.host.HostApp
import com.pafoid.skate.engine.platform.host.SurfaceSize
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AndroidPlatformHostTest {
    private val egl = FakeEgl()
    private val host = AndroidPlatformHost(egl)
    private val app = RecordingApp(egl)
    private var frameThread: Thread? = null
    private val failure = ConcurrentLinkedQueue<Throwable>()

    @After
    fun tearDown() {
        host.requestClose()
        frameThread?.join(5_000)
        assertFalse("the frame thread ended", frameThread?.isAlive == true)
        failure.peek()?.let { throw it }
    }

    private fun start(app: HostApp = this.app) {
        frameThread = Thread {
            try {
                host.attach()
                host.run(app)
            } catch (e: Throwable) {
                failure += e
            }
        }.also { it.start() }
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!condition()) {
            failure.peek()?.let { throw it }
            check(System.nanoTime() < end) { "timed out waiting for: $what (calls: ${app.calls})" }
            Thread.sleep(2)
        }
    }

    private fun framesAfter(count: Int = app.frames) = waitUntil("frames after $count") { app.frames > count + 2 }

    @Test
    fun attach_makesAContextCurrentOnThePbuffer_soTheGameCanBuildItsDevice() {
        host.attach()
        assertEquals(1, egl.contexts)
        assertTrue(egl.current)
        assertEquals(null, egl.window)
    }

    @Test
    fun frames_runOnlyWithAWindow_andSeeItsSize() {
        start()
        Thread.sleep(50)
        assertEquals("no window, no frames", 0, app.frames)
        host.surfaceCreated(WINDOW, 1280, 720)
        framesAfter(0)
        assertEquals(WINDOW, egl.window)
        assertEquals(SurfaceSize(1280, 720), host.surfaceSize())
        assertEquals(host.surfaceSize(), host.pointerAreaSize())
        assertTrue("every frame was presented", egl.swaps >= app.frames - 1)
        assertTrue("frames are drawn with the context current", app.drawnWithoutContext == 0)
        host.surfaceChanged(720, 1280)
        assertEquals(SurfaceSize(720, 1280), host.surfaceSize())
    }

    @Test
    fun pause_stopsTheFrames_andResume_startsThemAgainWithAZeroStep() {
        start()
        host.surfaceCreated(WINDOW, 64, 64)
        framesAfter()
        host.paused()
        waitUntil("paused") { "paused" in app.calls }
        val frames = app.frames
        Thread.sleep(50)
        assertEquals("no frames in the background", frames, app.frames)
        host.resumed()
        framesAfter(frames)
        val resumed = app.calls.indexOf("resumed")
        assertEquals("the first frame after resume has no time step", "frame 0.0", app.calls[resumed + 1])
        assertTrue("the context was kept", egl.contexts == 1)
    }

    @Test
    fun backAndPause_openAndToggleTheGamesPauseMenu() {
        val target = MenuTarget()
        start(GameLoop(host, target))
        host.surfaceCreated(WINDOW, 64, 64)
        host.backPressed()
        waitUntil("back opens the menu") { target.pauseMenuOpen }
        host.backPressed()
        waitUntil("back closes it") { !target.pauseMenuOpen }
        host.paused()
        waitUntil("going to the background opens it") { target.pauseMenuOpen }
        host.requestClose()
        frameThread!!.join(5_000)
        assertTrue("closing reached the game", target.shutDown)
    }

    @Test
    fun aContextLostOnSwap_isReplaced_andTheDeviceRebuildsOnTheNewOne() {
        val graphics = RecordingGraphics(egl)
        host.graphics = graphics
        start()
        host.surfaceCreated(WINDOW, 64, 64)
        framesAfter()
        egl.nextSwap = EglResult.CONTEXT_LOST
        waitUntil("restored") { graphics.events.size == 2 }
        assertEquals(listOf("lost with context 1", "restored with context 2 on the window"), graphics.events)
        framesAfter()
        assertEquals(WINDOW, egl.window)
    }

    @Test
    fun loseContext_replacesItEvenWhilePaused() {
        val graphics = RecordingGraphics(egl)
        host.graphics = graphics
        start()
        host.surfaceCreated(WINDOW, 64, 64)
        host.paused()
        waitUntil("paused") { "paused" in app.calls }
        host.loseContext()
        waitUntil("restored") { graphics.events.size == 2 }
        assertEquals(2, egl.contexts)
    }

    @Test
    fun surfaceDestroyed_returnsOnceTheFrameThreadReleasedTheWindow() {
        start()
        host.surfaceCreated(WINDOW, 64, 64)
        framesAfter()
        assertTrue(host.surfaceDestroyed())
        assertEquals("the window is released before surfaceDestroyed returns", null, egl.window)
        val frames = app.frames
        Thread.sleep(50)
        assertEquals("no frames without a window", frames, app.frames)
        host.surfaceCreated(WINDOW, 64, 64)
        framesAfter(frames)
    }

    @Test
    fun surfaceDestroyed_whileTheGameIsLoading_doesNotWait_andTheWindowIsNeverUsed() {
        host.attach()
        host.surfaceCreated(WINDOW, 64, 64)
        assertTrue(host.surfaceDestroyed())
        start()
        Thread.sleep(50)
        assertEquals(0, app.frames)
        assertEquals(0, egl.windowSurfaces)
    }

    @Test
    fun surfaceDestroyed_givesUpAfterItsTimeout_whenTheFrameThreadIsBusy() {
        val busy = CountDownLatch(1)
        val stuck = object : HostApp {
            override fun frame(dt: Float) {
                busy.await(5, TimeUnit.SECONDS)
            }
        }
        start(stuck)
        host.surfaceCreated(WINDOW, 64, 64)
        waitUntil("a frame started") { egl.windowSurfaces == 1 }
        Thread.sleep(20)
        assertFalse(host.surfaceDestroyed(timeoutMillis = 50))
        busy.countDown()
        waitUntil("released after the frame") { egl.window == null }
    }

    @Test
    fun aWindowLostOnSwap_stopsTheFrames_untilTheNextWindow() {
        start()
        host.surfaceCreated(WINDOW, 64, 64)
        framesAfter()
        egl.nextSwap = EglResult.SURFACE_LOST
        waitUntil("dropped") { egl.window == null }
        val frames = app.frames
        Thread.sleep(50)
        assertEquals(frames, app.frames)
        host.surfaceCreated(WINDOW, 64, 64)
        framesAfter(frames)
    }

    @Test
    fun requestClose_closesTheGameWithTheContextCurrent_thenDestroysIt() {
        var closed = false
        host.onClosed = { closed = true }
        start()
        host.surfaceCreated(WINDOW, 64, 64)
        framesAfter()
        host.requestClose()
        frameThread!!.join(5_000)
        assertEquals("closing", app.calls.last())
        assertTrue("closing ran with the context current", app.closedWithContext)
        assertFalse(egl.hasContext)
        assertEquals(null, egl.window)
        assertTrue(closed)
    }

    @Test
    fun close_forgetsTheGraphicsDevice_soTheClosedHostKeepsNothingOfTheGame() {
        host.graphics = RecordingGraphics(egl)
        start()
        host.surfaceCreated(WINDOW, 64, 64)
        framesAfter()
        host.requestClose()
        frameThread!!.join(5_000)
        assertEquals(null, host.graphics)
        host.release()
        assertEquals("release after run destroys nothing more", 1, egl.contexts)
    }

    @Test
    fun release_afterAGameThatFailedBeforeItsLoop_destroysTheContext_andForgetsTheDevice() {
        host.attach()
        host.graphics = RecordingGraphics(egl)
        host.release()
        assertFalse(egl.hasContext)
        assertEquals(null, host.graphics)
        assertTrue("a later surfaceDestroyed does not wait", host.surfaceDestroyed(timeoutMillis = 0))
        host.attach()
        assertEquals("a relaunch makes a new context", 2, egl.contexts)
    }

    @Test
    fun time_neverGoesBack() {
        val a = host.time()
        Thread.sleep(2)
        assertTrue(host.time() > a)
    }

    private class RecordingHint : FrameHint {
        val calls = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val threads = java.util.concurrent.ConcurrentHashMap.newKeySet<Thread>()
        @Volatile var frames = 0
        override fun begin() { calls += "begin"; threads += Thread.currentThread() }
        override fun frameDone(workNanos: Long) {
            check(workNanos >= 0)
            frames++
            threads += Thread.currentThread()
        }
        override fun end() { calls += "end"; threads += Thread.currentThread() }
    }

    @Test
    fun theHint_hearsEveryFrameOnTheFrameThread_betweenBeginAndEnd() {
        val egl = FakeEgl()
        val hint = RecordingHint()
        val host = AndroidPlatformHost(egl, hint = hint)
        val app = RecordingApp(egl)
        val thread = Thread { host.attach(); host.run(app) }.also { it.start() }
        host.surfaceCreated(Any(), 640, 360)
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (hint.frames < 3) { check(System.nanoTime() < end) { "no frames" }; Thread.sleep(2) }
        host.requestClose()
        thread.join(5_000)
        assertFalse(thread.isAlive)
        assertEquals(listOf("begin", "end"), hint.calls.toList())
        assertEquals("one frame report per frame", app.frames, hint.frames)
        assertEquals(setOf(thread), hint.threads.toSet())
    }

    private class RecordingApp(private val egl: FakeEgl) : HostApp {
        val calls = CopyOnWriteArrayList<String>()

        @Volatile
        var frames = 0

        @Volatile
        var drawnWithoutContext = 0

        @Volatile
        var closedWithContext = false

        override fun frame(dt: Float) {
            if (!egl.current) drawnWithoutContext++
            calls += "frame $dt"
            frames++
        }

        override fun paused() {
            calls += "paused"
        }

        override fun resumed() {
            calls += "resumed"
        }

        override fun backPressed() {
            calls += "back"
        }

        override fun closing() {
            closedWithContext = egl.current
            calls += "closing"
        }
    }

    private class RecordingGraphics(private val egl: FakeEgl) : AndroidPlatformHost.Graphics {
        val events = CopyOnWriteArrayList<String>()

        override fun contextLost() {
            events += "lost with context ${egl.contexts}"
        }

        override fun contextRestored() {
            events += "restored with context ${egl.contexts}" + if (egl.window != null && egl.current) " on the window" else ""
        }
    }

    private class MenuTarget : GameLoop.Target {
        @Volatile
        override var pauseMenuOpen = false

        @Volatile
        var shutDown = false

        override fun setPointerArea(width: Int, height: Int) = Unit
        override fun framebufferSize() = 64 to 64
        override fun resizeFramebuffer(width: Int, height: Int) = Unit
        override fun update(dt: Float) = Unit
        override fun present() = Unit
        override fun frameDone() = Thread.sleep(1)
        override fun shutdown() {
            shutDown = true
        }
    }

    /** One context at a time; counts what the host made. */
    internal class FakeEgl : EglBackend {
        @Volatile
        var contexts = 0

        @Volatile
        var windowSurfaces = 0

        @Volatile
        var swaps = 0

        @Volatile
        var window: Any? = null

        @Volatile
        var current = false

        @Volatile
        var nextSwap = EglResult.OK

        @Volatile
        override var hasContext = false

        override fun createContext() {
            check(!hasContext) { "one context at a time" }
            hasContext = true
            current = false
            contexts++
        }

        override fun createWindowSurface(window: Any): Boolean {
            check(hasContext && this.window == null)
            this.window = window
            windowSurfaces++
            return true
        }

        override fun destroyWindowSurface() {
            window = null
        }

        override fun makeCurrent(): EglResult {
            check(hasContext)
            current = true
            return EglResult.OK
        }

        override fun swap(): EglResult {
            check(current && window != null) { "swap without a current window surface" }
            swaps++
            return nextSwap.also { nextSwap = EglResult.OK }
        }

        override fun destroyContext() {
            hasContext = false
            current = false
            window = null
        }
    }

    private companion object {
        val WINDOW = Any()
    }
}
