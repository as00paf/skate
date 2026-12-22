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

class EditScriptPropertiesCommandTest {
    @AfterEach
    fun resetEditorViews() = EditorViews.reset()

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
        EditorViews.session = mockEditorSession(undo, logger)
        val component = ScriptComponent("a.kts")

        EditorViews.run(ScriptOps.editProperties, ScriptOps.Properties(Ref.live(component), mapOf("speed" to "4.0")))
        EditorViews.run(ScriptOps.editProperties, ScriptOps.Properties(Ref.live(component), mapOf("speed" to "4.0")))
        assertEquals(mapOf("speed" to "4.0"), component.properties.toMap())

        undo.undo()
        assertEquals(emptyMap(), component.properties.toMap())
        undo.redo()
        assertEquals(mapOf("speed" to "4.0"), component.properties.toMap())
    }
}
