package com.pafoid.skate.engine.core

import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.GLFW_DECORATED
import org.lwjgl.glfw.GLFW.GLFW_DONT_CARE
import org.lwjgl.glfw.GLFW.GLFW_FALSE
import org.lwjgl.glfw.GLFW.GLFW_TRUE
import org.lwjgl.glfw.GLFW.GLFW_VISIBLE
import org.lwjgl.glfw.GLFW.glfwCreateWindow
import org.lwjgl.glfw.GLFW.glfwDefaultWindowHints
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import org.lwjgl.glfw.GLFW.glfwGetMonitorWorkarea
import org.lwjgl.glfw.GLFW.glfwGetPrimaryMonitor
import org.lwjgl.glfw.GLFW.glfwGetVideoMode
import org.lwjgl.glfw.GLFW.glfwGetWindowAttrib
import org.lwjgl.glfw.GLFW.glfwGetWindowFrameSize
import org.lwjgl.glfw.GLFW.glfwGetWindowMonitor
import org.lwjgl.glfw.GLFW.glfwGetWindowPos
import org.lwjgl.glfw.GLFW.glfwGetWindowSize
import org.lwjgl.glfw.GLFW.glfwInit
import org.lwjgl.glfw.GLFW.glfwPollEvents
import org.lwjgl.glfw.GLFW.glfwSetWindowSizeLimits
import org.lwjgl.glfw.GLFW.glfwWindowHint
import org.lwjgl.system.MemoryUtil.NULL

/**
 * An exported game's window (undecorated, like [Window] creates it) goes fullscreen, then back. Windowed it
 * must be a decorated window of the project's size whose frame lies inside the monitor's work area, centred; fullscreen
 * again it must cover the monitor's video mode.
 */
@GpuTest
class WindowFullscreenGpuTest {
    @Test
    fun Fullscreen_Off_GivesAFramedProjectSizedWindow_CentredInTheWorkArea_AndOnAgain_TheMonitorSize() {
        assumeTrue(glfwInit(), "no GLFW")
        val primary = glfwGetPrimaryMonitor()
        assumeTrue(primary != NULL, "no monitor")
        val mode = glfwGetVideoMode(primary)!!
        val wx = IntArray(1)
        val wy = IntArray(1)
        val ww = IntArray(1)
        val wh = IntArray(1)
        glfwGetMonitorWorkarea(primary, wx, wy, ww, wh)
        val work = ScreenRect(wx[0], wy[0], ww[0], wh[0])
        val project = PROJECT_W to PROJECT_H
        assumeTrue(work.width >= PROJECT_W + 64 && work.height >= PROJECT_H + 96, "work area $work too small")

        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_DECORATED, GLFW_FALSE)
        val handle = glfwCreateWindow(project.first, project.second, "ecs64", NULL, NULL)
        check(handle != NULL) { "no window" }
        glfwSetWindowSizeLimits(handle, 1024, 768, GLFW_DONT_CARE, GLFW_DONT_CARE)
        try {
            val controller = WindowController(handle, project.first, project.second)

            controller.setFullscreen(true)
            glfwPollEvents()
            assertTrue(controller.isFullscreen(), "fullscreen on")
            assertEquals(mode.width() to mode.height(), size(handle), "fullscreen covers the video mode")

            controller.setFullscreen(false)
            glfwPollEvents()
            assertWindowed(handle, project, work)

            // Round trip: on again, then off again
            controller.setFullscreen(true)
            glfwPollEvents()
            assertEquals(primary, glfwGetWindowMonitor(handle))
            assertEquals(mode.width() to mode.height(), size(handle), "fullscreen again covers the video mode")
            controller.setFullscreen(false)
            glfwPollEvents()
            assertWindowed(handle, project, work)
        } finally {
            glfwDestroyWindow(handle)
        }
    }

    private fun assertWindowed(handle: Long, project: Pair<Int, Int>, work: ScreenRect) {
        val wx = work.x
        val wy = work.y
        val ww = work.width
        val wh = work.height
        assertEquals(NULL, glfwGetWindowMonitor(handle), "windowed")
        assertEquals(GLFW_TRUE, glfwGetWindowAttrib(handle, GLFW_DECORATED), "decorated")
        assertEquals(project, size(handle), "client area at the project's size")
        val l = IntArray(1)
        val t = IntArray(1)
        val r = IntArray(1)
        val b = IntArray(1)
        glfwGetWindowFrameSize(handle, l, t, r, b)
        assertTrue(t[0] > 0, "a title bar (frame top ${t[0]})")
        val x = IntArray(1)
        val y = IntArray(1)
        glfwGetWindowPos(handle, x, y)
        val left = x[0] - l[0]
        val top = y[0] - t[0]
        val right = x[0] + project.first + r[0]
        val bottom = y[0] + project.second + b[0]
        val rect = "window $left,$top-$right,$bottom in work area $wx,$wy-${wx + ww},${wy + wh}"
        assertTrue(left >= wx && top >= wy && right <= wx + ww && bottom <= wy + wh, rect)
        // centred, to a pixel of rounding
        assertTrue(kotlin.math.abs((left - wx) - (wx + ww - right)) <= 1, "centred horizontally: $rect")
        assertTrue(kotlin.math.abs((top - wy) - (wy + wh - bottom)) <= 1, "centred vertically: $rect")
    }

    private fun size(handle: Long): Pair<Int, Int> {
        val w = IntArray(1)
        val h = IntArray(1)
        glfwGetWindowSize(handle, w, h)
        return w[0] to h[0]
    }

    private companion object {
        const val PROJECT_W = 1280
        const val PROJECT_H = 800
    }
}
