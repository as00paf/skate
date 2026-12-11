package com.pafoid.skate.engine.render.rhi.gles

import org.lwjgl.glfw.GLFW.GLFW_CLIENT_API
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR
import org.lwjgl.glfw.GLFW.GLFW_FALSE
import org.lwjgl.glfw.GLFW.GLFW_OPENGL_ES_API
import org.lwjgl.glfw.GLFW.GLFW_VISIBLE
import org.lwjgl.glfw.GLFW.glfwCreateWindow
import org.lwjgl.glfw.GLFW.glfwGetProcAddress
import org.lwjgl.glfw.GLFW.glfwDefaultWindowHints
import org.lwjgl.glfw.GLFW.glfwMakeContextCurrent
import org.lwjgl.glfw.GLFW.glfwWindowHint
import org.lwjgl.opengl.GL
import org.lwjgl.opengles.GLES
import org.lwjgl.system.Configuration
import org.lwjgl.system.FunctionProvider
import java.nio.ByteBuffer

/**
 * Hidden GLFW windows with an ES 3.2 context from the desktop driver. Entry points come from GLFW, not LWJGL's GLES
 * loader, which would load an ANGLE `libGLESv2.dll`.
 */
object GlesTestContext {
    init {
        // Without it, GLES's static initializer loads libGLESv2.dll (ANGLE), which the build host does not have
        Configuration.OPENGLES_EXPLICIT_INIT.set(true)
    }

    fun hints() {
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CLIENT_API, GLFW_OPENGL_ES_API)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 2)
    }

    /**
     * LWJGL cannot hold desktop GL and GLES at once (both claim the same missing-function table), so GL is unloaded
     * first; [unloadFunctions] brings it back for later GL tests in the same fork.
     */
    fun loadFunctions() {
        if (GLES.getFunctionProvider() == null) {
            if (GL.getFunctionProvider() != null) GL.destroy()
            GLES.create(GLFW_ENTRY_POINTS)
        }
        GLES.createCapabilities()
    }

    fun unloadFunctions() {
        if (GLES.getFunctionProvider() == null) return
        GLES.destroy()
        GL.create()
    }

    /** Destroy it with glfwDestroyWindow. */
    fun createWindow(width: Int = 64, height: Int = 64): Long {
        hints()
        val window = glfwCreateWindow(width, height, "gles", 0, 0)
        check(window != 0L) { "The driver could not create an OpenGL ES 3.2 context" }
        glfwMakeContextCurrent(window)
        loadFunctions()
        return window
    }

    private val GLFW_ENTRY_POINTS = object : FunctionProvider {
        override fun getFunctionAddress(functionName: ByteBuffer): Long = glfwGetProcAddress(functionName)
    }
}
