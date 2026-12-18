package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.input.listeners.KeyListener
import com.pafoid.skate.engine.input.listeners.MouseListener
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/** The backend comes from the platform (a ServiceLoader service), not from a hard-coded GLFW default. */
class InputBackendsTest {

    @Test
    fun select_NoRegisteredBackend_IsNoInputBackend() {
        val empty = object : ClassLoader(null) {}
        assertSame(NoInputBackend, InputBackends.select(empty))
    }

    @Test
    fun NoInputBackend_ReportsNoDevices() {
        val b = NoInputBackend
        b.bindWindow(42L)
        b.attach(KeyListener(), MouseListener())
        b.setConnectionCallback { _, _ -> error("no pads to connect") }
        assertEquals(0, b.joystickSlots)
        assertFalse(b.isJoystickPresent(0))
        assertNull(b.joystickName(0))
        assertFalse(b.readGamepad(0, FloatArray(6), BooleanArray(GamepadConstants.BUTTON_COUNT)))
        assertNull(b.joystickAxes(0))
        assertNull(b.joystickButtons(0))
        assertEquals(CursorMode.NORMAL, b.cursorMode())
        assertFalse(b.setCursorMode(CursorMode.CAPTURED))
    }

    @Test
    fun bindWindow_DefaultsToNothing_ForBackendsWithoutAWindow() {
        val fake = FakeInputBackend()
        fake.bindWindow(7L)
        assertEquals(4, fake.joystickSlots)
    }
}
