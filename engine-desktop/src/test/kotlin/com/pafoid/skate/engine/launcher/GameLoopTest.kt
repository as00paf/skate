package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.input.ViewRect
import com.pafoid.skate.engine.platform.host.FakePlatformHost
import com.pafoid.skate.engine.platform.host.FakePlatformHost.Event
import com.pafoid.skate.engine.platform.host.SurfaceSize
import com.pafoid.skate.engine.project.AspectMode
import com.pafoid.skate.engine.project.DisplaySettings
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.ui.PauseSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GameLoopTest {
    private class RecordingTarget : GameLoop.Target {
        val calls = mutableListOf<String>()
        var framebuffer = 1280 to 720
        override var pauseMenuOpen = false
            set(value) { field = value; calls += "pauseMenu $value" }

        override fun pauseRequested(source: PauseSource) { calls += "request $source" }

        override fun setPointerArea(width: Int, height: Int) { calls += "pointer ${width}x$height" }
        override fun framebufferSize() = framebuffer
        override fun resizeFramebuffer(width: Int, height: Int) { framebuffer = width to height; calls += "resize ${width}x$height" }
        override fun update(dt: Float) { calls += "update $dt" }
        override fun present() { calls += "present" }
        var fixedPresent = false
        override fun setPointerRect(rect: ViewRect) {
            if (fixedPresent) calls += "pointerRect $rect" else super.setPointerRect(rect)
        }
        override fun present(window: IntRect, view: IntRect) {
            if (fixedPresent) calls += "present $window -> $view" else super.present(window, view)
        }
        override fun frameDone() { calls += "done" }
        override fun shutdown() { calls += "shutdown" }
    }

    private val host = FakePlatformHost()
    private val target = RecordingTarget()

    private fun run(vararg events: Event): List<String> {
        host.events += events
        host.run(GameLoop(host, target))
        return target.calls
    }

    @Test
    fun EachFrame_MapsPointers_UpdatesWithTheHostsTime_PresentsThenEnds() {
        val calls = run(Event.Frame(0.5), Event.Frame(0.25))
        assertEquals(
            listOf(
                "pointer 1280x720", "update 0.0", "present", "done",
                "pointer 1280x720", "update 0.25", "present", "done",
                "shutdown",
            ),
            calls,
        )
    }

    @Test
    fun ASurfaceChange_ResizesTheFramebufferOnce_AtThePixelSize() {
        val calls = run(
            Event.Frame(0.016),
            Event.Resize(SurfaceSize(2560, 1440), pointerArea = SurfaceSize(1280, 720)),
            Event.Frame(0.016),
            Event.Frame(0.016),
        )
        assertEquals(1, calls.count { it.startsWith("resize") })
        assertTrue("resize 2560x1440" in calls)
        assertEquals(3, calls.count { it == "pointer 1280x720" })
        assertEquals(2560 to 1440, target.framebuffer)
    }

    @Test
    fun AFixedAspect_RendersAtTheLetterboxSize_AndMapsPointersAndPresentsIntoIt() {
        target.fixedPresent = true
        host.events += listOf(
            Event.Resize(SurfaceSize(2560, 1080), pointerArea = SurfaceSize(1280, 540)),
            Event.Frame(0.016),
        )
        host.run(GameLoop(host, target, DisplaySettings(AspectMode.FIXED, 16f / 9f)))

        assertEquals(1920 to 1080, target.framebuffer)
        assertTrue("pointerRect ${ViewRect(160f, 0f, 960f, 540f)}" in target.calls, "${target.calls}")
        val present = "present ${IntRect(0, 0, 2560, 1080)} -> ${IntRect(320, 0, 1920, 1080)}"
        assertTrue(present in target.calls, "${target.calls}")
    }

    @Test
    fun AnEmptySurface_KeepsTheFramebuffer() {
        val calls = run(Event.Resize(SurfaceSize(0, 0)), Event.Frame(0.016))
        assertFalse(calls.any { it.startsWith("resize") })
    }

    @Test
    fun Back_TogglesThePauseMenu() {
        run(Event.Frame(0.016), Event.Back, Event.Frame(0.016), Event.Back)
        assertEquals(listOf("pauseMenu true", "pauseMenu false"), target.calls.filter { it.startsWith("pauseMenu") })
    }

    @Test
    fun BackAndBackground_TellTheGameBeforeOpeningTheMenu_NotWhenClosingIt() {
        run(Event.Frame(0.016), Event.Back, Event.Back, Event.Pause)
        assertEquals(
            listOf("request BACK", "pauseMenu true", "pauseMenu false", "request BACKGROUND", "pauseMenu true"),
            target.calls.filter { it.startsWith("pauseMenu") || it.startsWith("request") },
        )
    }

    @Test
    fun GoingToTheBackground_OpensThePauseMenu_AndResumingKeepsItOpen() {
        run(Event.Frame(0.016), Event.Pause, Event.Resume, Event.Frame(0.016))
        assertTrue(target.pauseMenuOpen)
        assertEquals(listOf("pauseMenu true"), target.calls.filter { it.startsWith("pauseMenu") })
    }

    @Test
    fun Quit_ClosesTheHostAfterTheFrame_AndShutsTheEngineDown() {
        host.events += listOf(Event.Frame(0.016), Event.Frame(0.016), Event.Frame(0.016))
        val quitAfterFirstFrame = object : GameLoop.Target by target {
            override fun frameDone() { target.frameDone(); host.requestClose() }
        }
        host.run(GameLoop(host, quitAfterFirstFrame))
        assertEquals(1, target.calls.count { it.startsWith("update") })
        assertEquals("shutdown", target.calls.last())
    }
}
