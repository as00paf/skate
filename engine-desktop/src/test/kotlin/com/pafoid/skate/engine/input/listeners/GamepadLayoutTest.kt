package com.pafoid.skate.engine.input.listeners

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW

class GamepadLayoutTest {

    @Test
    fun GamepadLayout_EveryEngineButtonReadsTheMatchingGlfwGamepadButton() {
        val expected = mapOf(
            GamepadConstants.BUTTON_A to GLFW.GLFW_GAMEPAD_BUTTON_A,
            GamepadConstants.BUTTON_B to GLFW.GLFW_GAMEPAD_BUTTON_B,
            GamepadConstants.BUTTON_X to GLFW.GLFW_GAMEPAD_BUTTON_X,
            GamepadConstants.BUTTON_Y to GLFW.GLFW_GAMEPAD_BUTTON_Y,
            GamepadConstants.BUTTON_LB to GLFW.GLFW_GAMEPAD_BUTTON_LEFT_BUMPER,
            GamepadConstants.BUTTON_RB to GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER,
            GamepadConstants.BUTTON_BACK to GLFW.GLFW_GAMEPAD_BUTTON_BACK,
            GamepadConstants.BUTTON_START to GLFW.GLFW_GAMEPAD_BUTTON_START,
            GamepadConstants.BUTTON_LS to GLFW.GLFW_GAMEPAD_BUTTON_LEFT_THUMB,
            GamepadConstants.BUTTON_RS to GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_THUMB,
            GamepadConstants.BUTTON_DPAD_UP to GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP,
            GamepadConstants.BUTTON_DPAD_RIGHT to GLFW.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT,
            GamepadConstants.BUTTON_DPAD_DOWN to GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN,
            GamepadConstants.BUTTON_DPAD_LEFT to GLFW.GLFW_GAMEPAD_BUTTON_DPAD_LEFT,
            GamepadConstants.BUTTON_GUIDE to GLFW.GLFW_GAMEPAD_BUTTON_GUIDE,
        )
        assertEquals(GamepadConstants.BUTTON_COUNT, expected.size)
        for ((engine, glfw) in expected) assertEquals(glfw, GamepadLayout.glfwButton(engine), "engine button $engine")
    }

    @Test
    fun GamepadLayout_ButtonsOutsideTheLayoutAreNeverDown() {
        assertEquals(-1, GamepadLayout.glfwButton(GamepadConstants.BUTTON_COUNT))
        assertEquals(-1, GamepadLayout.glfwButton(-1))
        assertFalse(GamepadLayout.isDown(20) { true })
    }

    @Test
    fun GamepadLayout_IsDownReadsTheMappedGlfwButton() {
        val down = setOf(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP)
        assertTrue(GamepadLayout.isDown(GamepadConstants.BUTTON_DPAD_UP) { it in down })
        assertFalse(GamepadLayout.isDown(GamepadConstants.BUTTON_RS) { it in down })
    }
}
