package com.pafoid.skate.engine.input

/**
 * The devices as [player] sees them. The single player (-1) reads the keyboard, the mouse and the pads by player slot
 * (pad n is player n's pad; pad 0 falls back to the lowest seated pad, so one pad of any slot still plays). A local
 * player (0 and up) reads only their own gamepad, whatever pad is asked for: the keyboard and mouse belong to no
 * player, so they read as released and 0, and an empty slot reads as a neutral pad.
 * Pointer contract: positions in render-target pixels, mouse buttons owned by the game view, deltas in cursor units.
 */
class ProviderRawInput(private val provider: InputProvider, val player: Int = -1) : RawInput {
    private val keyboard = player < 0

    private fun jid(pad: Int) = when {
        !keyboard -> provider.players.joystick(player)
        pad == 0 -> provider.players.primaryJoystick()
        else -> provider.players.joystick(pad)
    }

    override fun isKeyDown(key: Int) = keyboard && provider.isKeyPressed(key)
    override fun wasKeyPressed(key: Int) = keyboard && provider.keyBeginPress(key)
    override fun wasMouseButtonPressed(button: Int) = keyboard && provider.mouseListener.viewButtonBeginPress(button)
    override fun isMouseButtonDown(button: Int) = keyboard && provider.mouseListener.isViewButtonDown(button)
    override fun mouseX() = if (keyboard) provider.mouseListener.viewTarget().first else 0f
    override fun mouseY() = if (keyboard) provider.mouseListener.viewTarget().second else 0f
    override fun isPointerTouch() = keyboard && provider.mouseListener.touch
    override fun mouseDeltaX() = if (keyboard) provider.getMouseDx() else 0f
    override fun mouseDeltaY() = if (keyboard) provider.getMouseDy() else 0f
    override fun scrollY() = if (keyboard) provider.getMouseScrollY() else 0f
    override fun isGamepadConnected(pad: Int) = provider.isJoystickPresent(jid(pad))
    override fun gamepadAxis(axis: Int, pad: Int) = provider.getAxis(jid(pad), axis)
    override fun isGamepadButtonDown(button: Int, pad: Int) = provider.getButtons(jid(pad))?.getOrNull(button) ?: false
    override fun wasGamepadButtonPressed(button: Int, pad: Int) = provider.buttonBeginPress(jid(pad), button)
    override fun isCursorCaptured() = keyboard && provider.isCursorDisabled()
}
