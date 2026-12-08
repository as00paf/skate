package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.events.ScriptEditorAction
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.ScriptEditorActionHandler
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** EDT-123: the Script inspector's path field changes the script as one undoable command, not per keystroke. */
class SetScriptPathCommandTest {
    @Test
    fun SetScriptPath_ExecuteAndUndo() {
        val component = ScriptComponent("Scripts/a.kts")
        val command = SetScriptPathCommand(component, " Scripts/b.kts ")
        command.execute()
        assertEquals("Scripts/b.kts", component.path, "trimmed")
        command.undo()
        assertEquals("Scripts/a.kts", component.path)
        assertTrue(SetScriptPathCommand(component, "Scripts/a.kts").isNoOp)
        assertFalse(command.isNoOp)
    }

    @Test
    fun SetScriptPath_ThroughTheHandler_IsOneUndoStep() {
        val events = EventSystem()
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        val undo = UndoRedoManager(events, logger)
        ScriptEditorActionHandler(events, undo, logger)
        val component = ScriptComponent("Scripts/a.kts")

        events.publish(ScriptEditorAction.SetPath(component, "Scripts/b.kts"))
        events.publish(ScriptEditorAction.SetPath(component, "Scripts/b.kts"))
        assertEquals("Scripts/b.kts", component.path)
        assertEquals(1, undo.getUndoCount(), "the same path again records nothing")

        undo.undo()
        assertEquals("Scripts/a.kts", component.path)
        undo.redo()
        assertEquals("Scripts/b.kts", component.path)
    }
}
