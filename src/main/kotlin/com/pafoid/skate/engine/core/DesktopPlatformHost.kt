package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.platform.host.HostApp
import com.pafoid.skate.engine.platform.host.PlatformHost
import com.pafoid.skate.engine.platform.host.SurfaceSize
import org.lwjgl.glfw.GLFW

/**
 * The desktop's [PlatformHost] (ECS-50): [window]'s frame loop, GLFW's clock and the window's sizes. A desktop window
 * keeps running when minimized and has no back button, so it sends no lifecycle or back events, as before the seam.
 * It moves to the desktop module with TLG-12 slice 2.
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
