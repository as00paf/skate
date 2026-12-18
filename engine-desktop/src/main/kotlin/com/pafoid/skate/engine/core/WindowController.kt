package com.pafoid.skate.engine.core

import org.lwjgl.glfw.GLFW.GLFW_MAXIMIZED
import org.lwjgl.glfw.GLFW.GLFW_TRUE
import org.lwjgl.glfw.GLFW.glfwGetMonitorWorkarea
import org.lwjgl.glfw.GLFW.glfwGetWindowAttrib
import org.lwjgl.glfw.GLFW.glfwGetWindowMonitor
import org.lwjgl.glfw.GLFW.glfwGetWindowPos
import org.lwjgl.glfw.GLFW.glfwGetWindowSize
import org.lwjgl.glfw.GLFW.glfwIconifyWindow
import org.lwjgl.glfw.GLFW.glfwMaximizeWindow
import org.lwjgl.glfw.GLFW.glfwRestoreWindow
import org.lwjgl.glfw.GLFW.glfwSetWindowPos
import org.lwjgl.glfw.GLFW.glfwSetWindowShouldClose
import org.lwjgl.glfw.GLFW.glfwSetWindowSize
import org.lwjgl.system.MemoryUtil.NULL

/**
 * [windowedWidth] x [windowedHeight] is the client size a window gets when it leaves fullscreen: the project's
 * resolution at first, then the last size the player gave the framed window.
 */
class WindowController(
    val glfwWindow: Long,
    windowedWidth: Int = 1920,
    windowedHeight: Int = 1080,
) {

    var isFixingMaximize = false
    var onToggleMaximize: ((Boolean) -> Unit)? = null

    private var preMaximizeWidth = 1920
    private var preMaximizeHeight = 1080
    private var preMaximizeX = 0
    private var preMaximizeY = 10

    var isLogicallyMaximized = false
        private set

    private val fullscreen = WindowFullscreen(this, windowedWidth, windowedHeight)

    val windowedWidth: Int get() = fullscreen.windowedWidth
    val windowedHeight: Int get() = fullscreen.windowedHeight

    fun minimize() {
        glfwIconifyWindow(glfwWindow)
    }

    fun toggleMaximize() {
        if (isMaximized()) {
            restore()
        } else {
            maximize()
        }
    }

    fun maximize() {
        val widthBuffer = IntArray(1)
        val heightBuffer = IntArray(1)
        val xBuffer = IntArray(1)
        val yBuffer = IntArray(1)
        glfwGetWindowSize(glfwWindow, widthBuffer, heightBuffer)
        glfwGetWindowPos(glfwWindow, xBuffer, yBuffer)
        preMaximizeWidth = widthBuffer[0]
        preMaximizeHeight = heightBuffer[0]
        preMaximizeX = xBuffer[0]
        preMaximizeY = yBuffer[0]

        isLogicallyMaximized = true
        glfwMaximizeWindow(glfwWindow)
    }

    fun restore() {
        isLogicallyMaximized = false
        glfwRestoreWindow(glfwWindow)
        glfwSetWindowPos(glfwWindow, preMaximizeX, preMaximizeY)
        glfwSetWindowSize(glfwWindow, preMaximizeWidth, preMaximizeHeight)
    }

    fun close() {
        glfwSetWindowShouldClose(glfwWindow, true)
    }

    fun isMaximized(): Boolean {
        return isLogicallyMaximized || glfwGetWindowAttrib(glfwWindow, GLFW_MAXIMIZED) == GLFW_TRUE
    }

    fun setLogicallyMaximized(maximized: Boolean) {
        this.isLogicallyMaximized = maximized
        onToggleMaximize?.invoke(isMaximized())
    }

    fun fixMaximizeBounds() {
        val monitor = monitorUnder(glfwWindow)
        val mx = IntArray(1)
        val my = IntArray(1)
        val mw = IntArray(1)
        val mh = IntArray(1)
        glfwGetMonitorWorkarea(monitor, mx, my, mw, mh)
        glfwSetWindowPos(glfwWindow, mx[0], my[0])
        glfwSetWindowSize(glfwWindow, mw[0], mh[0])
    }

    fun isFullscreen(): Boolean = glfwGetWindowMonitor(glfwWindow) != NULL

    /**
     * On: exclusive fullscreen on the window's current monitor at its video mode. Off: a decorated window at
     * [windowedWidth] x [windowedHeight], centred in the current monitor's work area and shrunk to fit it.
     */
    fun setFullscreen(enabled: Boolean) {
        if (enabled) fullscreen.enter() else fullscreen.leave()
    }
}
