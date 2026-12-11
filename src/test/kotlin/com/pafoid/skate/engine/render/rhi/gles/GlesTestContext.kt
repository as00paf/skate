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
 * Desktop OpenGL ES 3.2 contexts for the GL ES backend's GPU tests (AND-2): a hidden GLFW window with an ES context
 * created through the desktop driver (WGL_EXT_create_context_es2_profile). LWJGL's GLES would load an ANGLE
 * `libGLESv2.dll`; it takes the driver's entry points from GLFW instead, which falls back to `opengl32.dll`'s exports
 * for the GL 1.1 ones.
 */
object GlesTestContext {
    init {
        // Without it, GLES's static initializer loads libGLESv2.dll (ANGLE), which the build host does not have
        Configuration.OPENGLES_EXPLICIT_INIT.set(true)
    }

    /** Window hints of an ES 3.2 context; the window is hidden. */
    fun hints() {
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CLIENT_API, GLFW_OPENGL_ES_API)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 2)
    }

    /**
     * Loads LWJGL's ES entry points for the context current on this thread. LWJGL cannot hold desktop GL and GLES at
     * once (both claim the same missing-function table), so desktop GL is unloaded first; [unloadFunctions] brings it
     * back for the GL tests that run after these in the same fork.
     */
    fun loadFunctions() {
        if (GLES.getFunctionProvider() == null) {
            if (GL.getFunctionProvider() != null) GL.destroy()
            GLES.create(GLFW_ENTRY_POINTS)
        }
        GLES.createCapabilities()
    }

    /** Unloads GLES and loads desktop GL again. */
    fun unloadFunctions() {
        if (GLES.getFunctionProvider() == null) return
        GLES.destroy()
        GL.create()
    }

    /** A new hidden window whose ES 3.2 context is current, with its functions loaded. Destroy it with glfwDestroyWindow. */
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
