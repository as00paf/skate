package com.pafoid.skate.engine.core

import org.lwjgl.glfw.GLFW.GLFW_DECORATED
import org.lwjgl.glfw.GLFW.GLFW_DONT_CARE
import org.lwjgl.glfw.GLFW.GLFW_MAXIMIZED
import org.lwjgl.glfw.GLFW.GLFW_TRUE
import org.lwjgl.glfw.GLFW.glfwGetMonitorPos
import org.lwjgl.glfw.GLFW.glfwGetMonitorWorkarea
import org.lwjgl.glfw.GLFW.glfwGetMonitors
import org.lwjgl.glfw.GLFW.glfwGetPrimaryMonitor
import org.lwjgl.glfw.GLFW.glfwGetVideoMode
import org.lwjgl.glfw.GLFW.glfwGetWindowAttrib
import org.lwjgl.glfw.GLFW.glfwGetWindowFrameSize
import org.lwjgl.glfw.GLFW.glfwGetWindowMonitor
import org.lwjgl.glfw.GLFW.glfwGetWindowPos
import org.lwjgl.glfw.GLFW.glfwGetWindowSize
import org.lwjgl.glfw.GLFW.glfwRestoreWindow
import org.lwjgl.glfw.GLFW.glfwSetWindowAttrib
import org.lwjgl.glfw.GLFW.glfwSetWindowMonitor
import org.lwjgl.glfw.GLFW.glfwSetWindowPos
import org.lwjgl.glfw.GLFW.glfwSetWindowSize
import org.lwjgl.system.MemoryUtil.NULL

/**
 * [WindowController]'s fullscreen switch. [windowedWidth] x [windowedHeight] is the client size the window
 * gets back when it leaves fullscreen: the project's resolution at first, then the last size of the framed window.
 */
internal class WindowFullscreen(
    private val controller: WindowController,
    windowedWidth: Int,
    windowedHeight: Int,
) {
    private val glfwWindow get() = controller.glfwWindow

    var windowedWidth = windowedWidth
        private set
    var windowedHeight = windowedHeight
        private set

    /** Exclusive fullscreen on the window's monitor, at its video mode. */
    fun enter() {
        val monitor = currentMonitor()
        val vidMode = glfwGetVideoMode(monitor) ?: return
        rememberWindowedSize()
        glfwSetWindowMonitor(glfwWindow, monitor, 0, 0, vidMode.width(), vidMode.height(), vidMode.refreshRate())
    }

    /** A decorated window at the windowed size, shrunk to fit and centred in the monitor's work area. */
    fun leave() {
        val workArea = workArea(currentMonitor())
        if (controller.isLogicallyMaximized) controller.setLogicallyMaximized(false)
        if (glfwGetWindowAttrib(glfwWindow, GLFW_MAXIMIZED) == GLFW_TRUE) glfwRestoreWindow(glfwWindow)
        val first = WindowedPlacement.place(workArea, windowedWidth, windowedHeight)
        glfwSetWindowMonitor(glfwWindow, NULL, first.x, first.y, first.width, first.height, GLFW_DONT_CARE)
        glfwSetWindowAttrib(glfwWindow, GLFW_DECORATED, GLFW_TRUE)
        // The frame is known only once the window is decorated: fit and centre the whole window, frame included
        val frame = frameInsets()
        val placed = WindowedPlacement.place(workArea, windowedWidth, windowedHeight, frame)
        glfwSetWindowSize(glfwWindow, placed.width, placed.height)
        // The size limits may refuse the size: centre what the window really got
        val (w, h) = windowSize()
        val final = WindowedPlacement.place(workArea, w, h, frame)
        glfwSetWindowPos(glfwWindow, final.x, final.y)
    }

    /** A framed, restored window's size becomes the size it gets back after fullscreen. */
    private fun rememberWindowedSize() {
        if (controller.isFullscreen() || controller.isMaximized()) return
        if (glfwGetWindowAttrib(glfwWindow, GLFW_DECORATED) != GLFW_TRUE) return
        val (w, h) = windowSize()
        if (w > 0 && h > 0) {
            windowedWidth = w
            windowedHeight = h
        }
    }

    private fun currentMonitor(): Long {
        val monitor = glfwGetWindowMonitor(glfwWindow)
        return if (monitor != NULL) monitor else monitorUnder(glfwWindow)
    }

    private fun windowSize(): Pair<Int, Int> {
        val w = IntArray(1)
        val h = IntArray(1)
        glfwGetWindowSize(glfwWindow, w, h)
        return w[0] to h[0]
    }

    private fun frameInsets(): FrameInsets {
        val l = IntArray(1)
        val t = IntArray(1)
        val r = IntArray(1)
        val b = IntArray(1)
        glfwGetWindowFrameSize(glfwWindow, l, t, r, b)
        return FrameInsets(l[0], t[0], r[0], b[0])
    }

    private fun workArea(monitor: Long): ScreenRect {
        val x = IntArray(1)
        val y = IntArray(1)
        val w = IntArray(1)
        val h = IntArray(1)
        glfwGetMonitorWorkarea(monitor, x, y, w, h)
        if (w[0] > 0 && h[0] > 0) return ScreenRect(x[0], y[0], w[0], h[0])
        val mode = glfwGetVideoMode(monitor)
        glfwGetMonitorPos(monitor, x, y)
        return ScreenRect(x[0], y[0], mode?.width() ?: 1920, mode?.height() ?: 1080)
    }
}

/** The monitor under the window's centre, else the primary monitor. */
internal fun monitorUnder(glfwWindow: Long): Long {
    val wx = IntArray(1)
    val wy = IntArray(1)
    val ww = IntArray(1)
    val wh = IntArray(1)
    glfwGetWindowPos(glfwWindow, wx, wy)
    glfwGetWindowSize(glfwWindow, ww, wh)
    val cx = wx[0] + ww[0] / 2
    val cy = wy[0] + wh[0] / 2
    val monitors = glfwGetMonitors() ?: return glfwGetPrimaryMonitor()
    val under = (0 until monitors.capacity()).map { monitors[it] }
        .firstOrNull { monitorBounds(it)?.contains(cx, cy) == true }
    return under ?: glfwGetPrimaryMonitor()
}

private fun monitorBounds(monitor: Long): ScreenRect? {
    val mode = glfwGetVideoMode(monitor) ?: return null
    val mx = IntArray(1)
    val my = IntArray(1)
    glfwGetMonitorPos(monitor, mx, my)
    return ScreenRect(mx[0], my[0], mode.width(), mode.height())
}
