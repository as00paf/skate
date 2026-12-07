package com.pafoid.skate.engine.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR
import org.lwjgl.glfw.GLFW.GLFW_FALSE
import org.lwjgl.glfw.GLFW.GLFW_OPENGL_CORE_PROFILE
import org.lwjgl.glfw.GLFW.GLFW_OPENGL_DEBUG_CONTEXT
import org.lwjgl.glfw.GLFW.GLFW_OPENGL_FORWARD_COMPAT
import org.lwjgl.glfw.GLFW.GLFW_OPENGL_PROFILE
import org.lwjgl.glfw.GLFW.GLFW_SAMPLES
import org.lwjgl.glfw.GLFW.GLFW_TRUE

/** REN-69 (for AST-30): macOS gets the forward-compatible core profile it needs; other systems keep their hints. */
class GlContextHintsTest {
    private val previous = listOf(
        GLFW_SAMPLES to 4,
        GLFW_OPENGL_DEBUG_CONTEXT to GLFW_FALSE,
        GLFW_CONTEXT_VERSION_MAJOR to 3,
        GLFW_CONTEXT_VERSION_MINOR to 3,
    )

    @Test
    fun OnMacOS_TheCoreProfileAndForwardCompatAreRequested() {
        for (os in listOf("Mac OS X", "macOS", "Darwin")) {
            val hints = GlContextHints.hints(os, GLFW_FALSE)
            assertTrue(GlContextHints.isMac(os))
            assertEquals(GLFW_OPENGL_CORE_PROFILE, hints.toMap()[GLFW_OPENGL_PROFILE], os)
            assertEquals(GLFW_TRUE, hints.toMap()[GLFW_OPENGL_FORWARD_COMPAT], os)
            assertEquals(previous, hints.take(4), "still OpenGL 3.3 with MSAA: $os")
        }
    }

    @Test
    fun OnWindowsAndLinux_TheHintsAreUnchanged() {
        for (os in listOf("Windows 11", "Windows 10", "Linux", "")) {
            assertFalse(GlContextHints.isMac(os))
            assertEquals(previous, GlContextHints.hints(os, GLFW_FALSE), os)
        }
        assertEquals(GLFW_TRUE, GlContextHints.hints("Linux", GLFW_TRUE).toMap()[GLFW_OPENGL_DEBUG_CONTEXT], "the debug flag passes through")
    }
}
