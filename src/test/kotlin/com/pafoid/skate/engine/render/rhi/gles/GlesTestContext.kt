package com.pafoid.skate.engine.render.rhi.gles

import org.lwjgl.glfw.GLFW.GLFW_CLIENT_API
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR
import org.lwjgl.glfw.GLFW.GLFW_FALSE
import org.lwjgl.glfw.GLFW.GLFW_OPENGL_DEBUG_CONTEXT
import org.lwjgl.glfw.GLFW.GLFW_OPENGL_ES_API
import org.lwjgl.glfw.GLFW.GLFW_TRUE
import org.lwjgl.glfw.GLFW.GLFW_VISIBLE
import org.lwjgl.glfw.GLFW.glfwCreateWindow
import org.lwjgl.glfw.GLFW.glfwDefaultWindowHints
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import org.lwjgl.glfw.GLFW.glfwGetCurrentContext
import org.lwjgl.glfw.GLFW.glfwGetProcAddress
import org.lwjgl.glfw.GLFW.glfwInit
import org.lwjgl.glfw.GLFW.glfwMakeContextCurrent
import org.lwjgl.glfw.GLFW.glfwWindowHint
import org.lwjgl.opengl.GL
import org.lwjgl.opengles.GLDebugMessageCallback
import org.lwjgl.opengles.GLES
import org.lwjgl.opengles.GLES32.GL_DEBUG_OUTPUT
import org.lwjgl.opengles.GLES32.GL_DEBUG_OUTPUT_SYNCHRONOUS
import org.lwjgl.opengles.GLES32.GL_DEBUG_TYPE_ERROR
import org.lwjgl.opengles.GLES32.glDebugMessageCallback
import org.lwjgl.opengles.GLES32.glEnable
import org.lwjgl.system.Configuration
import org.lwjgl.system.FunctionProvider
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList

object GlesTestContext {
    init {
        Configuration.OPENGLES_EXPLICIT_INIT.set(true)
    }

    fun hints() {
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CLIENT_API, GLFW_OPENGL_ES_API)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 2)
        glfwWindowHint(GLFW_OPENGL_DEBUG_CONTEXT, GLFW_TRUE)
    }

    val available: Boolean by lazy {
        if (!glfwInit()) return@lazy false
        val current = glfwGetCurrentContext()
        hints()
        val window = glfwCreateWindow(16, 16, "gles probe", 0, 0)
        if (window != 0L) glfwDestroyWindow(window)
        glfwMakeContextCurrent(current)
        window != 0L
    }

    val errors = CopyOnWriteArrayList<String>()

    private val errorCallback = GLDebugMessageCallback.create { _, type, _, _, length, message, _ ->
        if (type == GL_DEBUG_TYPE_ERROR) errors += GLDebugMessageCallback.getMessage(length, message)
    }

    fun loadFunctions() {
        if (GLES.getFunctionProvider() == null) {
            if (GL.getFunctionProvider() != null) GL.destroy()
            GLES.create(GLFW_ENTRY_POINTS)
        }
        if (GLES.createCapabilities().GLES32) {
            glEnable(GL_DEBUG_OUTPUT)
            glEnable(GL_DEBUG_OUTPUT_SYNCHRONOUS)
            glDebugMessageCallback(errorCallback, 0)
        }
    }

    fun unloadFunctions() {
        if (GLES.getFunctionProvider() == null) return
        GLES.destroy()
        GL.create()
    }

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
