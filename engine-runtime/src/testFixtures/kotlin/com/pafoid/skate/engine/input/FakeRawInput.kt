package com.pafoid.skate.engine.input

/**
 * [RawInput] read from what a test holds: [keys], gamepad [buttons] and [axes]. A held key or button also counts
 * as pressed this frame. The mouse moves by [mouseDx], [mouseDy] and has no buttons.
 */
open class FakeRawInput(var connected: Boolean = true) : RawInput {
    val keys = mutableSetOf<Int>()
    val buttons = mutableSetOf<Int>()
    val axes = FloatArray(6)
    var mouseDx = 0f
    var mouseDy = 0f
    var captured = false

    override fun isKeyDown(key: Int) = key in keys
    override fun wasKeyPressed(key: Int) = key in keys
    override fun isMouseButtonDown(button: Int) = false
    override fun wasMouseButtonPressed(button: Int) = false
    override fun mouseX() = 0f
    override fun mouseY() = 0f
    override fun mouseDeltaX() = mouseDx
    override fun mouseDeltaY() = mouseDy
    override fun scrollY() = 0f
    override fun isGamepadConnected(pad: Int) = connected
    override fun gamepadAxis(axis: Int, pad: Int) = axes[axis]
    override fun isGamepadButtonDown(button: Int, pad: Int) = button in buttons
    override fun wasGamepadButtonPressed(button: Int, pad: Int) = button in buttons
    override fun isCursorCaptured() = captured

    fun releaseAll() {
        keys.clear()
        buttons.clear()
        axes.fill(0f)
    }
}
