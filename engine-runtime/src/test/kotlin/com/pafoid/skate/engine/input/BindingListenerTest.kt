package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.input.listeners.GamepadConstants
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BindingListenerTest {
    private val raw = FakeRawInput()
    private val listener = BindingListener(raw)
    private val gate = listener.gate(raw)
    private val answers = ArrayList<ActionBinding?>()

    private fun listen(scheme: InputScheme? = null, timeout: Float = 0f) =
        listener.listen(scheme, timeout) { answers += it }

    private fun frame(dt: Float = 0.1f) = listener.update(dt)

    @Test
    fun Listener_GivesTheNextPress_AndHidesItUntilItIsLetGo() {
        listen()
        raw.keys += Keys.E
        assertFalse(gate.isKeyDown(Keys.E), "hidden before the listener has even seen it")
        frame()

        assertEquals(listOf<ActionBinding?>(ActionBinding.Key(Keys.E)), answers)
        assertFalse(listener.isListening)
        assertFalse(gate.isKeyDown(Keys.E) || gate.wasKeyPressed(Keys.E))
        raw.keys += Keys.W
        assertTrue(gate.isKeyDown(Keys.W), "other keys work again")

        raw.keys -= Keys.E
        frame()
        raw.keys += Keys.E
        assertTrue(gate.isKeyDown(Keys.E))
        assertFalse(listener.isBlocking)
    }

    @Test
    fun Listener_IgnoresWhatWasHeldWhenItStarted_UntilItIsPressedAgain() {
        raw.keys += Keys.ENTER
        raw.axes[GamepadConstants.AXIS_LEFT_X] = 1f
        listen()
        frame()
        assertTrue(answers.isEmpty())

        raw.releaseAll()
        frame()
        raw.keys += Keys.ENTER
        frame()
        assertEquals(listOf<ActionBinding?>(ActionBinding.Key(Keys.ENTER)), answers)
    }

    @Test
    fun Listener_EscapeAndStartCancel_WhateverTheDevice_AndStayHidden() {
        listen(InputScheme.GAMEPAD)
        raw.keys += Keys.ESCAPE
        frame()
        assertEquals(listOf<ActionBinding?>(null), answers)
        assertFalse(gate.wasKeyPressed(Keys.ESCAPE), "the menu does not close")

        raw.releaseAll()
        frame()
        listen(InputScheme.KEYBOARD_MOUSE)
        raw.buttons += GamepadConstants.BUTTON_START
        frame()
        assertEquals(listOf<ActionBinding?>(null, null), answers)
        assertFalse(gate.wasGamepadButtonPressed(GamepadConstants.BUTTON_START))
    }

    @Test
    fun Listener_TakesOnlyTheDeviceAskedFor_AndNeverF11() {
        listen(InputScheme.GAMEPAD)
        raw.keys += Keys.E
        frame()
        assertTrue(answers.isEmpty())
        raw.buttons += GamepadConstants.BUTTON_X
        frame()
        assertEquals(listOf<ActionBinding?>(ActionBinding.GamepadButton(GamepadConstants.BUTTON_X)), answers)

        raw.releaseAll()
        frame()
        listen()
        raw.keys += 300
        frame()
        assertEquals(1, answers.size)
        assertTrue(listener.isListening)
    }

    @Test
    fun Listener_SticksNeedAFullPush_AndKeepTheirDirection() {
        listen()
        raw.axes[GamepadConstants.AXIS_LEFT_Y] = -0.5f
        frame()
        assertTrue(answers.isEmpty(), "a stick that leans is not a choice")
        raw.axes[GamepadConstants.AXIS_LEFT_Y] = -0.9f
        frame()
        assertEquals(
            listOf<ActionBinding?>(ActionBinding.GamepadAxis(GamepadConstants.AXIS_LEFT_Y, -1f)), answers,
        )
        assertEquals(0f, gate.gamepadAxis(GamepadConstants.AXIS_LEFT_Y))
        raw.axes[GamepadConstants.AXIS_LEFT_Y] = -0.1f
        frame()
        assertEquals(-0.1f, gate.gamepadAxis(GamepadConstants.AXIS_LEFT_Y))
    }

    @Test
    fun Listener_TimeoutCancelAndANewRequest_AnswerNullOnce() {
        listen(timeout = 0.25f)
        repeat(5) { frame() }
        assertEquals(listOf<ActionBinding?>(null), answers)

        val cancelFirst = listen()
        listen()
        assertEquals(2, answers.size, "the first request is cancelled by the second")
        cancelFirst()
        assertTrue(listener.isListening, "a finished request cancels nothing")
        listener.cancel()
        listener.cancel()
        assertEquals(listOf<ActionBinding?>(null, null, null), answers)
    }
}
