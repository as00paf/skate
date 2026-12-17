package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.events.ScriptEditorAction
import com.pafoid.skate.editor.operations.mockEditorSession
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.ScriptEditorActionHandler
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EditScriptPropertiesCommandTest {

    @Test
    fun EditScriptProperties_ExecuteAndUndoSwapTheWholeMap() {
        val component = ScriptComponent("a.kts", mutableMapOf("speed" to "1.0", "old" to "x"))
        val command = EditScriptPropertiesCommand(component, mapOf("speed" to "2.0"))

        command.execute()
        assertEquals(mapOf("speed" to "2.0"), component.properties.toMap())
        command.undo()
        assertEquals(mapOf("speed" to "1.0", "old" to "x"), component.properties.toMap())
    }

    @Test
    fun EditScriptProperties_SameValuesIsNoOp() {
        val component = ScriptComponent("a.kts", mutableMapOf("speed" to "1.0"))

        assertTrue(EditScriptPropertiesCommand(component, mapOf("speed" to "1.0")).isNoOp)
        assertFalse(EditScriptPropertiesCommand(component, mapOf("speed" to "3.0")).isNoOp)
    }

    @Test
    fun EditScriptProperties_UndoRedoThroughHandler() {
        val events = EventSystem()
        val logger = LoggerService()
        val undo = UndoRedoManager(events, logger)
        ScriptEditorActionHandler(events, mockEditorSession(undo, logger))
        val component = ScriptComponent("a.kts")

        events.publish(ScriptEditorAction.EditProperties(component, mapOf("speed" to "4.0")))
        events.publish(ScriptEditorAction.EditProperties(component, mapOf("speed" to "4.0")))
        assertEquals(mapOf("speed" to "4.0"), component.properties.toMap())

        undo.undo()
        assertEquals(emptyMap(), component.properties.toMap())
        undo.redo()
        assertEquals(mapOf("speed" to "4.0"), component.properties.toMap())
    }
}
