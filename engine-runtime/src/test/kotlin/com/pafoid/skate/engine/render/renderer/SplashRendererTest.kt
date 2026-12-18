package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.VAOLoader
import io.mockk.mockk
import org.joml.Vector2f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SplashRendererTest {
    private var now = 100.0
    private val loaded = ArrayList<String>()
    private var binds = 0

    private fun splash() = SplashRenderer(
        vaoLoader = mockk<VAOLoader>(relaxed = true),
        shader = { mockk(relaxed = true) },
        loadTexture = { path -> loaded += path; Texture(width = 64, height = 32) },
        onTarget = { draw -> binds++; draw() },
        targetSize = { 640 to 400 },
        clock = { now },
    )

    @Test
    fun Show_LoadsTheImage_AndBlankOrNoTimeShowsNothing() {
        val s = splash()
        assertFalse(s.show("", 2f), "a blank packed path is 'no splash'")
        assertFalse(s.show("Textures/splash.png", 0f))
        assertFalse(s.show("Textures/splash.png", Float.NaN))
        assertTrue(loaded.isEmpty())
        assertFalse(s.isShowing)

        assertTrue(s.show("Textures/splash.png", 2f))
        assertTrue(s.isShowing)
        assertEquals(listOf("Textures/splash.png"), loaded)
    }

    @Test
    fun DrawFrame_StartsTheClockAtTheFirstFrame_AndEndsTheSplashAfterItsTime() {
        val s = splash()
        s.show("Textures/splash.png", 2f)
        now = 500.0 // a slow start: the splash has not been drawn yet, so it has not used any of its time
        s.drawFrame()
        assertEquals(1, binds)
        now = 501.9
        s.drawFrame()
        assertEquals(2, binds)
        assertTrue(s.isShowing)
        now = 502.0
        s.drawFrame()
        assertEquals(2, binds, "over: nothing drawn")
        assertFalse(s.isShowing)
    }

    @Test
    fun Show_ClampsTheTimeLikeTheProject() {
        val s = splash()
        s.show("a.png", 60f)
        s.drawFrame()
        now += Project.MAX_SPLASH_SECONDS - 0.01
        s.drawFrame()
        assertTrue(s.isShowing)
        now += 0.02
        s.drawFrame()
        assertFalse(s.isShowing)
    }

    @Test
    fun Hide_EndsItAtOnce() {
        val s = splash()
        s.show("a.png", 2f)
        s.hide()
        s.drawFrame()
        assertEquals(0, binds)
        assertFalse(s.isShowing)
    }

    @Test
    fun Timeline_IsOpaque_ThenFadesOutOverItsLastHalfSecond() {
        val t = SplashTimeline(2f)
        assertEquals(1f, t.alpha(0f))
        assertEquals(1f, t.alpha(1.5f))
        assertEquals(0.5f, t.alpha(1.75f), 1e-5f)
        assertEquals(0f, t.alpha(2f))
        assertFalse(t.isOver(1.99f))
        assertTrue(t.isOver(2f))
        assertEquals(0f, t.progress(0f))
        assertEquals(0.5f, t.progress(1f))
        assertEquals(1f, t.progress(3f))
    }

    @Test
    fun Timeline_ShortSplash_FadesOverItsSecondHalf() {
        val t = SplashTimeline(0.4f)
        assertEquals(0.2f, t.fadeSeconds, 1e-6f)
        assertEquals(1f, t.alpha(0.2f), 1e-5f)
        assertEquals(0.5f, t.alpha(0.3f), 1e-5f)
    }

    @Test
    fun Fit_KeepsTheImageAspect_WithBlackBarsAroundIt() {
        val out = Vector2f()
        // 2:1 on 16:10: full width, 80 % of the height
        assertEquals(Vector2f(1f, 0.8f), SplashTimeline.fit(64, 32, 640, 400, out))
        // 1:1 on 16:10: full height, 62.5 % of the width
        assertEquals(Vector2f(0.625f, 1f), SplashTimeline.fit(100, 100, 640, 400, out))
        assertEquals(Vector2f(1f, 1f), SplashTimeline.fit(1920, 1080, 1280, 720, out))
        assertEquals(Vector2f(1f, 1f), SplashTimeline.fit(0, 0, 640, 400, out), "unknown size fills the target")
    }
}
