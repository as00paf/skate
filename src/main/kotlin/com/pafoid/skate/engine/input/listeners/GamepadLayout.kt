package com.pafoid.skate.engine.input.listeners

/**
 * Maps GLFW's standard gamepad layout (`glfwGetGamepadState`, `GLFW_GAMEPAD_BUTTON_*`: Guide at 8, thumbs 9-10,
 * D-pad 11-14) onto the engine's [GamepadConstants] layout (thumbs 8-9, D-pad 10-13, Guide 14), which every binding,
 * scheme and editor overlay already uses. Free of GLFW so it can be unit tested.
 */
object GamepadLayout {
    private const val GLFW_GUIDE = 8

    /** GLFW gamepad button index read for engine button [engineButton], or -1 when there is none. */
    fun glfwButton(engineButton: Int): Int = when (engineButton) {
        in 0..7 -> engineButton
        in 8..13 -> engineButton + 1
        GamepadConstants.BUTTON_GUIDE -> GLFW_GUIDE
        else -> -1
    }

    /** Engine button [engineButton] as read from GLFW gamepad buttons through [glfwDown]. */
    inline fun isDown(engineButton: Int, glfwDown: (Int) -> Boolean): Boolean =
        glfwButton(engineButton).let { it >= 0 && glfwDown(it) }
}
