package com.pafoid.skate.engine.core

import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR
import org.lwjgl.glfw.GLFW.GLFW_OPENGL_CORE_PROFILE
import org.lwjgl.glfw.GLFW.GLFW_OPENGL_DEBUG_CONTEXT
import org.lwjgl.glfw.GLFW.GLFW_OPENGL_FORWARD_COMPAT
import org.lwjgl.glfw.GLFW.GLFW_OPENGL_PROFILE
import org.lwjgl.glfw.GLFW.GLFW_SAMPLES
import org.lwjgl.glfw.GLFW.GLFW_TRUE

/**
 * The GLFW hints of the OpenGL 3.3 context (REN-69). macOS only creates 3.2+ contexts as a forward-compatible core
 * profile, so a macOS export asks for exactly that; on Windows and Linux the hints are unchanged (driver default
 * profile, which keeps the compatibility contexts the editor has always used there).
 */
object GlContextHints {
    /** True when [osName] (the `os.name` property, e.g. "Mac OS X") is macOS. */
    fun isMac(osName: String): Boolean = osName.lowercase().let { it.startsWith("mac") || it.contains("darwin") }

    /** (hint, value) pairs in the order [Window] applies them with `glfwWindowHint`. */
    fun hints(osName: String = System.getProperty("os.name").orEmpty(), debug: Int): List<Pair<Int, Int>> = buildList {
        add(GLFW_SAMPLES to 4)
        add(GLFW_OPENGL_DEBUG_CONTEXT to debug)
        add(GLFW_CONTEXT_VERSION_MAJOR to 3)
        add(GLFW_CONTEXT_VERSION_MINOR to 3)
        if (isMac(osName)) {
            add(GLFW_OPENGL_PROFILE to GLFW_OPENGL_CORE_PROFILE)
            add(GLFW_OPENGL_FORWARD_COMPAT to GLFW_TRUE)
        }
    }
}
