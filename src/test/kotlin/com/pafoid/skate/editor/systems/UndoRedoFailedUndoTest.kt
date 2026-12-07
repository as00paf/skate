package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.engine.core.EventSystem
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** ECS-35: an undo that reports a failure opens the error dialog, stays undoable and stops an undo-to. */
class UndoRedoFailedUndoTest {
    private val events = EventSystem()
    private val manager = UndoRedoManager(events, mockk(relaxed = true))
    private val errors = mutableListOf<EditorError>().also { list -> events.subscribe<EditorError> { list += it } }

    private class Write(var undoFails: Boolean = false) : ReportsFailure {
        override val errorTitleKey = "error.test.title"
        var undoFailure: String? = null
        var applied = false
        override fun execute() { applied = true }
        override fun undo() {
            if (undoFails) { undoFailure = "read-only"; return }
            undoFailure = null
            applied = false
        }
        // Like ImportStoreAssetCommand: "applied", false after an undo that worked, which must not read as a failure.
        override fun wasSuccessful() = applied
        override fun undoFailure() = undoFailure
        override fun getDisplayName() = "Write"
        override fun getTargetName(): String? = null
    }

    private class Plain : Command {
        var undone = 0
        override fun execute() {}
        override fun undo() { undone++ }
        override fun getDisplayName() = "Plain"
        override fun getTargetName(): String? = null
    }

    @Test
    fun FailedUndo_ReportsAndStaysOnTheUndoStack() {
        val command = Write(undoFails = true)
        manager.executeCommand(command)

        assertFalse(manager.undo())

        assertEquals(listOf(EditorError("error.test.title", "read-only")), errors)
        assertEquals(listOf(command), manager.getUndoHistory())
        assertEquals(0, manager.getRedoCount())
    }

    @Test
    fun SuccessfulUndo_MovesToRedoWithoutAnError() {
        val write = Write()
        manager.executeCommand(write)
        manager.executeCommand(Plain())

        assertTrue(manager.undo())
        assertTrue(manager.undo())

        assertTrue(errors.isEmpty())
        assertFalse(write.applied)
        assertEquals(2, manager.getRedoCount())
        assertFalse(manager.undo(), "nothing left to undo")
    }

    @Test
    fun UndoTo_StopsAtAFailedUndoInsteadOfLooping() {
        val bottom = Plain()
        val failing = Write(undoFails = true)
        val top = Plain()
        listOf(bottom, failing, top).forEach(manager::executeCommand)

        manager.undoTo(0)

        assertEquals(1, top.undone)
        assertEquals(0, bottom.undone)
        assertEquals(listOf(bottom, failing), manager.getUndoHistory())
        assertEquals(1, errors.size)
    }
}
