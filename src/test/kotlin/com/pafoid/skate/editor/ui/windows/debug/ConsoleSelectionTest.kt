package com.pafoid.skate.editor.ui.windows.debug

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ConsoleSelectionTest {
    private class Row(val text: String)

    private val rows = listOf(Row("a"), Row("b"), Row("c"), Row("same"), Row("same"), Row("f"))
    private val selection = ConsoleSelection<Row>()

    private fun copied() = selection.copyText(rows) { it.text }

    @Test
    fun Press_SelectsTheRowAlone() {
        selection.press(rows, 1)
        selection.release()
        selection.press(rows, 2)
        assertEquals("c\n", copied())
    }

    @Test
    fun Drag_SelectsEveryRowBetweenPressAndPointer() {
        selection.press(rows, 1)
        selection.dragTo(rows, 4)
        assertEquals("b\nc\nsame\nsame\n", copied())
        selection.dragTo(rows, 0)
        selection.release()
        assertEquals("a\nb\n", copied())
    }

    @Test
    fun Drag_AfterReleaseDoesNothing() {
        selection.press(rows, 1)
        selection.release()
        selection.dragTo(rows, 5)
        assertEquals("b\n", copied())
    }

    @Test
    fun ShiftPress_SelectsFromTheAnchor() {
        selection.press(rows, 4)
        selection.release()
        selection.press(rows, 2, shift = true)
        assertEquals("c\nsame\nsame\n", copied())
    }

    @Test
    fun CtrlPress_TogglesAndCtrlDragAddsToTheSelection() {
        selection.press(rows, 0)
        selection.release()
        selection.press(rows, 2, ctrl = true)
        selection.dragTo(rows, 3)
        selection.release()
        assertEquals("a\nc\nsame\n", copied())
        selection.press(rows, 0, ctrl = true)
        assertFalse(rows[0] in selection)
    }

    @Test
    fun RightClick_OnAnUnselectedRowSelectsIt_OnASelectedRowKeepsTheSelection() {
        selection.press(rows, 1)
        selection.dragTo(rows, 2)
        selection.release()
        selection.contextPress(rows, 2)
        assertEquals("b\nc\n", copied())
        selection.contextPress(rows, 5)
        assertEquals("f\n", copied())
    }

    @Test
    fun SelectAll_TakesEveryShownRow_AndCopyFollowsTheShownOrder() {
        selection.selectAll(rows)
        assertEquals(rows.size, selection.size)
        assertEquals("a\nb\nc\nsame\nsame\nf\n", copied())
        assertEquals("b\n", selection.copyText(listOf(rows[1])) { it.text })
    }

    @Test
    fun Clear_LeavesNothingToCopy() {
        selection.selectAll(rows)
        selection.clear()
        assertTrue(selection.isEmpty)
        assertNull(copied())
        assertEquals(-1, selection.anchor)
    }

    @Test
    fun OutOfRangeIndices_AreIgnored() {
        selection.press(rows, 9)
        selection.contextPress(rows, -1)
        assertTrue(selection.isEmpty)
    }
}
