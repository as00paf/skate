package com.pafoid.skate.engine.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The pure parts of the text input: text edits, the on-screen keyboard's grid, keys and geometry. */
class UiTextInputModelTest {

    @Test
    fun Type_AppendsUpToMaxLength_DroppingControlCharacters() {
        assertEquals("Bob", UiTextEditing.type("Bo", "b", 8))
        assertEquals("Bobb", UiTextEditing.type("Bo", "b\tb\n", 8))
        assertEquals("abcd", UiTextEditing.type("ab", "cdef", 4))
        assertEquals("ab", UiTextEditing.type("ab", "", 4))
    }

    @Test
    fun Lengths_CountCodePoints_SoAnEmojiIsOneCharacter_AndErasesWhole() {
        val smile = String(Character.toChars(0x1F600))
        assertEquals("a$smile", UiTextEditing.type("a", smile + "b", 2))
        assertEquals("a", UiTextEditing.erase("a$smile"))
        assertEquals("", UiTextEditing.erase(""))
        assertEquals("a$smile", UiTextEditing.clip("a${smile}cd", 2))
    }

    @Test
    fun SetTextFromUser_ClipsAndReportsOnlyChanges() {
        val changes = mutableListOf<String>()
        val field = UITextInputComponent(maxLength = 3).apply { onChanged = { changes += it } }
        field.setTextFromUser("abcdef")
        field.setTextFromUser("abc")
        assertEquals("abc", field.text)
        assertEquals(listOf("abc"), changes)
    }

    @Test
    fun Keyboard_LeftRightWrapInsideTheRow() {
        val state = UiKeyboardState()
        UiOnScreenKeyboard.move(state, UiDirection.LEFT)
        assertEquals('J', UiOnScreenKeyboard.keyAt(state).char)
        UiOnScreenKeyboard.move(state, UiDirection.RIGHT)
        assertEquals('A', UiOnScreenKeyboard.keyAt(state).char)
    }

    @Test
    fun Keyboard_UpDownKeepTheColumn_AndReachTheWideKeys() {
        val state = UiKeyboardState(row = 0, index = 4) // E
        UiOnScreenKeyboard.move(state, UiDirection.DOWN)
        assertEquals('O', UiOnScreenKeyboard.keyAt(state).char)
        UiOnScreenKeyboard.move(state, UiDirection.UP)
        UiOnScreenKeyboard.move(state, UiDirection.UP) // wraps to the bottom row: E's column is under Space
        assertEquals(UiKeyAction.SPACE, UiOnScreenKeyboard.keyAt(state).action)
        UiOnScreenKeyboard.move(state, UiDirection.RIGHT)
        assertEquals(UiKeyAction.DELETE, UiOnScreenKeyboard.keyAt(state).action)
        UiOnScreenKeyboard.move(state, UiDirection.UP) // Delete spans columns 6-7: lands on the digit at its center
        assertEquals('7', UiOnScreenKeyboard.keyAt(state).char)
        UiOnScreenKeyboard.move(state, UiDirection.DOWN)
        UiOnScreenKeyboard.move(state, UiDirection.DOWN) // wraps to the top
        assertEquals('H', UiOnScreenKeyboard.keyAt(state).char)
    }

    @Test
    fun Keys_TypeInTheCurrentCase_EraseAndCloseOnDone() {
        val field = UITextInputComponent(maxLength = 4)
        val state = UiKeyboardState()
        val rows = UiOnScreenKeyboard.rows
        fun press(row: Int, index: Int) = UiOnScreenKeyboard.press(field, state, rows[row][index])

        assertEquals(UiKeyResult.EDITED, press(0, 0))
        assertEquals(UiKeyResult.NONE, press(4, 0)) // case
        assertTrue(state.lowerCase)
        press(0, 1)
        press(4, 1) // space
        assertEquals("Ab ", field.text)
        press(3, 9)
        assertEquals(UiKeyResult.NONE, press(3, 9), "full: nothing typed")
        assertEquals("Ab 9", field.text)
        assertEquals(UiKeyResult.EDITED, press(4, 2)) // delete
        assertEquals("Ab ", field.text)
        assertEquals(UiKeyResult.CLOSED, press(4, 3))
    }

    @Test
    fun Panel_SitsCenteredAtTheBottom_AndShrinksOnANarrowCanvas() {
        val wide = UiOnScreenKeyboard.panelRect(UiRectF(0f, 0f, 1920f, 1080f))
        assertEquals(UiOnScreenKeyboard.WIDTH, wide.w)
        assertEquals(1080f, wide.y + wide.h)
        assertEquals((1920f - wide.w) / 2f, wide.x)
        val narrow = UiOnScreenKeyboard.panelRect(UiRectF(100f, 0f, 600f, 1080f))
        assertEquals(100f, narrow.x)
        assertEquals(600f, narrow.w)
    }

    @Test
    fun KeyRects_StayInsideThePanel_AndHitFindsTheKey() {
        val panel = UiOnScreenKeyboard.panelRect(UiRectF(0f, 0f, 1920f, 1080f))
        val rects = UiOnScreenKeyboard.keyRects(panel)
        assertEquals(UiOnScreenKeyboard.rows.sumOf { it.size }, rects.size)
        rects.forEach { (_, r) ->
            assertTrue(r.x >= panel.x && r.right <= panel.right && r.y >= panel.y && r.bottom <= panel.bottom)
        }
        val (doneKey, doneRect) = rects.last()
        assertEquals(UiKeyAction.DONE, doneKey.action)
        assertEquals(4 to 3, UiOnScreenKeyboard.hit(panel, doneRect.x + 1f, doneRect.y + 1f))
        val g = rects.first { it.first.char == 'G' }.second
        assertEquals(0 to 6, UiOnScreenKeyboard.hit(panel, g.x + g.w / 2f, g.y + g.h / 2f))
        assertNull(UiOnScreenKeyboard.hit(panel, panel.x + 1f, panel.y + 1f), "the padding is no key")
    }

    @Test
    fun Factory_TextInput_HasAPlaceholderKey_AndCountsAsAWidget() {
        val go = UiFactory.create(UiKind.TEXT_INPUT)
        val input = go.components.filterIsInstance<UITextInputComponent>().single()
        assertNotNull(go.components.filterIsInstance<UIElementComponent>().singleOrNull())
        assertEquals(UiFactory.DEFAULT_TEXT_INPUT_KEY, input.placeholderKey)
        assertTrue(UiRequirements.isWidget(input))
        assertFalse(input.keyboardOpen)
    }
}
