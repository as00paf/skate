package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.operations.Ref
import com.pafoid.skate.editor.operations.ScriptOps
import com.pafoid.skate.editor.operations.mockEditorSession
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import org.junit.jupiter.api.AfterEach
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SetScriptPathCommandTest {
    @AfterEach
    fun resetEditorViews() = EditorViews.reset()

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
        EditorViews.session = mockEditorSession(undo, logger)
        val component = ScriptComponent("Scripts/a.kts")

        EditorViews.run(ScriptOps.setPath, ScriptOps.SetPath(Ref.live(component), "Scripts/b.kts"))
        EditorViews.run(ScriptOps.setPath, ScriptOps.SetPath(Ref.live(component), "Scripts/b.kts"))
        assertEquals("Scripts/b.kts", component.path)
        assertEquals(1, undo.getUndoCount(), "the same path again records nothing")

        undo.undo()
        assertEquals("Scripts/a.kts", component.path)
        undo.redo()
        assertEquals("Scripts/b.kts", component.path)
    }
}
