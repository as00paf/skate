package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StringListEditTest {

    @Test
    fun StringListEdit_AddRemoveMoveSetReturnNewLists() {
        val start = listOf("a", "b", "c")
        assertEquals(listOf("a", "b", "c", ""), StringListEdit.add(start))
        assertEquals(listOf("a", "b", "c", "d"), StringListEdit.add(start, "d"))
        assertEquals(listOf("a", "c"), StringListEdit.remove(start, 1))
        assertEquals(listOf("b", "c", "a"), StringListEdit.move(start, 0, 2))
        assertEquals(listOf("a", "c", "b"), StringListEdit.move(start, 2, 1))
        assertEquals(listOf("a", "x", "c"), StringListEdit.set(start, 1, "x"))
        assertEquals(listOf("a", "b", "c"), start, "the source list is never changed")
    }

    @Test
    fun StringListEdit_OutOfRangeLeavesTheListAlone() {
        val start = listOf("a", "b")
        assertSame(start, StringListEdit.remove(start, 2))
        assertSame(start, StringListEdit.move(start, 0, -1))
        assertSame(start, StringListEdit.move(start, 1, 2))
        assertSame(start, StringListEdit.set(start, 5, "x"))
        assertSame(start, StringListEdit.set(start, 0, "a"))
    }

    @Test
    fun StringListEdit_ApplyReplacesReadOnlyListsAndRefillsMutableOnes() {
        var replaced: List<String>? = null
        StringListEdit.apply(emptyList<String>(), listOf("jump")) { replaced = it }
        assertEquals(listOf("jump"), replaced)

        val held = arrayListOf("a")
        replaced = null
        StringListEdit.apply(held, listOf("b", "c")) { replaced = it }
        assertEquals(null, replaced, "a mutable list is refilled in place")
        assertEquals(listOf("b", "c"), held)
    }

    @Test
    fun InputStateLists_EditsFromReadOnlyDefaultsAreOneUndoableChange() {
        val input = InputStateComponent()
        val tracker = InspectorEditTracker { 0L }
        // A typing gesture over several frames: the add, then the text, while the text box stays active.
        tracker.track(input) { input.actionBindings = StringListEdit.add(input.actionBindings) }
        assertTrue(tracker.settle(anyItemActive = true).isEmpty(), "no edit while the text box is active")
        tracker.track(input) { input.actionBindings = StringListEdit.set(input.actionBindings, 0, "ju") }
        tracker.track(input) { input.actionBindings = StringListEdit.set(input.actionBindings, 0, "jump") }
        tracker.track(input) { input.contexts = StringListEdit.add(input.contexts, "vehicle") }
        val edit = tracker.settle(anyItemActive = false).single()
        assertEquals(setOf("actionBindings", "contexts"), edit.changes.keys.map { it.name }.toSet())

        val command = EditComponentFieldsCommand(input, edit.changes)
        command.undo()
        assertEquals(emptyList<String>(), input.actionBindings)
        assertEquals(emptyList<String>(), input.contexts)
        command.execute()
        assertEquals(listOf("jump"), input.actionBindings)
        assertEquals(listOf("vehicle"), input.contexts)
    }
}
