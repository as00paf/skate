package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.platform.host.HostApp
import com.pafoid.skate.engine.platform.host.PlatformHost
import com.pafoid.skate.engine.platform.host.SurfaceSize
import org.lwjgl.glfw.GLFW

/**
 * A desktop window keeps running when minimized and has no back button, so it sends no lifecycle or back events.
 */
class DesktopPlatformHost(private val window: Window) : PlatformHost {
    private val w = IntArray(1)
    private val h = IntArray(1)

    override fun time(): Double = GLFW.glfwGetTime()

    override fun surfaceSize(): SurfaceSize {
        GLFW.glfwGetFramebufferSize(window.glfwWindow, w, h)
        return SurfaceSize(w[0], h[0])
    }

    override fun pointerAreaSize(): SurfaceSize {
        GLFW.glfwGetWindowSize(window.glfwWindow, w, h)
        return SurfaceSize(w[0], h[0])
    }

    override fun run(app: HostApp) = window.show(onClose = app::closing, updateCallback = app::frame)

    override fun requestClose() = GLFW.glfwSetWindowShouldClose(window.glfwWindow, true)
}
