package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.input.listeners.GamepadConstants
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TypingGateTest {
    private val raw = FakeRawInput()
    private var typing = false
    private val gate = TypingGate(raw) { typing }
    private val actions = UiNavigationActions.register(ActionMap()).apply {
        val jump = listOf(ActionBinding.Key(Keys.SPACE), ActionBinding.GamepadButton(GamepadConstants.BUTTON_A))
        define(action(JUMP, InputContext.GAMEPLAY, jump))
        define(action(TURN, InputContext.GAMEPLAY, listOf(ActionBinding.Key(Keys.LEFT))))
        define(action(LEAVE, InputContext.GAMEPLAY, listOf(ActionBinding.Key(Keys.ESCAPE))))
        define(action(LETTER_MENU, InputContext.UI, listOf(ActionBinding.Key(Keys.W))))
    }
    private val schemes = InputSchemeTracker()
    private val reader = ActionInputReader(raw, actions, schemes = schemes).also { it.typingGate = gate }

    private fun action(id: String, context: InputContext, defaults: List<ActionBinding>) =
        ActionDefinition(id, context, "Test", defaults = defaults)

    private fun frame(vararg keys: Int) {
        raw.keys.clear()
        raw.keys += keys.toSet()
        gate.update()
        reader.update()
    }

    @Test
    fun Typing_HidesKeysFromActionsAndDirectReads() {
        frame(Keys.SPACE, Keys.LEFT)
        assertTrue(reader.isActionDown(JUMP) && reader.isActionDown(TURN) && reader.isKeyDown(Keys.SPACE))

        typing = true
        frame(Keys.SPACE, Keys.LEFT)
        assertFalse(reader.isActionDown(JUMP) || reader.isActionDown(TURN))
        assertEquals(0f, reader.actionValue(JUMP))
        assertFalse(reader.isKeyDown(Keys.SPACE) || reader.wasKeyPressed(Keys.SPACE))
    }

    @Test
    fun Typing_KeepsEscapeAndUiNavigation_ButNotUiActionsOnLetters() {
        typing = true
        frame(Keys.ESCAPE, Keys.ENTER, Keys.TAB, Keys.UP, Keys.W)
        val navigation = listOf(
            UiNavigationActions.CANCEL, UiNavigationActions.PAUSE, UiNavigationActions.CONFIRM,
            UiNavigationActions.NEXT, UiNavigationActions.UP, LEAVE,
        )
        navigation.forEach { assertTrue(reader.isActionDown(it), it) }
        assertTrue(reader.wasKeyPressed(Keys.ESCAPE))
        assertFalse(reader.isActionDown(LETTER_MENU))
    }

    @Test
    fun Typing_KeepsGamepadActions() {
        typing = true
        raw.buttons += GamepadConstants.BUTTON_A
        frame()
        assertTrue(reader.isActionDown(JUMP) && reader.isActionDown(UiNavigationActions.CONFIRM))
    }

    @Test
    fun Typing_StillMakesTheKeyboardTheActiveDevice() {
        raw.buttons += GamepadConstants.BUTTON_A
        frame()
        assertEquals(InputScheme.GAMEPAD, schemes.active)
        raw.buttons.clear()
        typing = true
        frame(Keys.W)
        assertEquals(InputScheme.KEYBOARD_MOUSE, schemes.active)
    }

    @Test
    fun AKeyHeldWhenTypingEnds_ActsOnlyOnceItIsPressedAgain() {
        reader.wasActionPressed(JUMP)
        typing = true
        frame(Keys.SPACE)
        typing = false
        frame(Keys.SPACE, Keys.LEFT)
        assertFalse(reader.isActionDown(JUMP) || reader.wasActionPressed(JUMP) || reader.isKeyDown(Keys.SPACE))
        assertTrue(reader.isActionDown(TURN), "a key pressed after typing ended acts")

        frame()
        frame(Keys.SPACE)
        assertTrue(reader.wasActionPressed(JUMP) && reader.isKeyDown(Keys.SPACE))
    }

    private companion object {
        const val JUMP = "jump"
        const val TURN = "turn"
        const val LEAVE = "leave"
        const val LETTER_MENU = "menu.letter"
    }
}
