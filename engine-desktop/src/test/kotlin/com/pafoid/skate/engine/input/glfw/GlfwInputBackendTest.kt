package com.pafoid.skate.engine.input.glfw

import com.pafoid.skate.engine.input.CursorMode
import com.pafoid.skate.engine.input.InputBackends
import com.pafoid.skate.engine.input.KeyAction
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.MouseButtons
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW

class GlfwInputBackendTest {

    @Test
    fun CursorMode_RoundTripsGlfwValues_AndUnknownFallsBackToNormal() {
        CursorMode.entries.forEach { assertEquals(it, cursorModeOf(glfwCursorValue(it))) }
        assertEquals(GLFW.GLFW_CURSOR_DISABLED, glfwCursorValue(CursorMode.CAPTURED))
        assertEquals(CursorMode.NORMAL, cursorModeOf(-1))
    }

    @Test
    fun EngineCodes_AreGlfwCodes() {
        assertEquals(GLFW.GLFW_PRESS, KeyAction.PRESS)
        assertEquals(GLFW.GLFW_RELEASE, KeyAction.RELEASE)
        assertEquals(GLFW.GLFW_REPEAT, KeyAction.REPEAT)
        assertEquals(GLFW.GLFW_MOUSE_BUTTON_LEFT, MouseButtons.LEFT)
        assertEquals(GLFW.GLFW_MOUSE_BUTTON_RIGHT, MouseButtons.RIGHT)
        assertEquals(GLFW.GLFW_MOUSE_BUTTON_MIDDLE, MouseButtons.MIDDLE)
        assertEquals(GLFW.GLFW_KEY_LEFT_CONTROL, Keys.LEFT_CONTROL)
        assertEquals(GLFW.GLFW_KEY_RIGHT_CONTROL, Keys.RIGHT_CONTROL)
    }

    @Test
    fun JoystickSlots_AreGlfwJoysticks() {
        assertEquals(GLFW.GLFW_JOYSTICK_LAST + 1, GlfwInputBackend().joystickSlots)
    }

    @Test
    fun Desktop_RegistersGlfwAsThePlatformBackend_FreshPerCreate() {
        val a = InputBackends.create()
        val b = InputBackends.create()
        assertTrue(a is GlfwInputBackend, "META-INF/services must register GlfwInputBackend, got $a")
        assertNotSame(a, b)
    }

    @Test
    fun Detach_DropsTheEnginesConnectionCallback_WithoutAGlfwCall() {
        val backend = GlfwInputBackend()
        val events = mutableListOf<Pair<Int, Boolean>>()
        backend.setConnectionCallback { jid, connected -> events += jid to connected }
        backend.deliverConnection(2, GLFW.GLFW_CONNECTED)
        assertEquals(listOf(2 to true), events)
        assertTrue(backend.isAttached)

        backend.detach()
        backend.deliverConnection(2, GLFW.GLFW_DISCONNECTED)
        assertEquals(listOf(2 to true), events, "a detached backend no longer reaches the engine")
        assertFalse(backend.isAttached)
        backend.detach()
    }

    @Test
    fun BindWindow_SetsTheTargetWindow() {
        val backend = GlfwInputBackend()
        backend.bindWindow(1234L)
        assertEquals(1234L, backend.window)
    }
}
