package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.events.ViewportAction
import com.pafoid.skate.editor.imgui.ViewportFullScreen
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW

/** EDT-89: F12 full screen is view state: it toggles without touching Undo, and Undo never toggles it. */
class ViewportFullScreenTest {
    private val events = EventSystem()
    private val undo = UndoRedoManager(events, LoggerService().apply { consoleSink = { _, _ -> } })
    private val fullScreen = ViewportFullScreen()

    init {
        EditorEventHandler(events, fullScreen).init()
    }

    private class Edit : Command {
        var applied = 0
        override fun execute() { applied++ }
        override fun undo() { applied-- }
        override fun getDisplayName() = "Edit"
        override fun getTargetName(): String? = null
    }

    @Test
    fun F12_TogglesFullScreen_WithoutAnUndoEntry() {
        assertEquals(GLFW.GLFW_KEY_F12, EditorShortcuts.FULLSCREEN.combo(com.pafoid.skate.editor.data.EditorInputMappings()).key)
        events.publish(ViewportAction.ToggleFullScreen)
        assertTrue(fullScreen.on)
        assertEquals(0, undo.getUndoCount(), "no Undo entry")
        events.publish(ViewportAction.ToggleFullScreen)
        assertFalse(fullScreen.on)
        assertEquals(0, undo.getUndoCount())
    }

    @Test
    fun UndoAndRedo_UndoTheEdit_NotTheFullScreen_AndKeepRedo() {
        val edit = Edit()
        undo.executeCommand(edit)
        events.publish(ViewportAction.ToggleFullScreen)
        undo.undo()
        assertEquals(0, edit.applied, "Ctrl+Z undoes the edit, not the full screen")
        assertTrue(fullScreen.on, "full screen stays on")
        events.publish(ViewportAction.ToggleFullScreen)
        assertEquals(1, undo.getRedoCount(), "toggling full screen keeps Redo")
        undo.redo()
        assertEquals(1, edit.applied)
    }
}
