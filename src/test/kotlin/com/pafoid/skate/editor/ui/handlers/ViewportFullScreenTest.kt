package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.data.EditorInputMappings
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.imgui.ViewportFullScreen
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.ActionContext
import com.pafoid.skate.editor.ui.actions.EditorActions
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.WindowControls
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW

class ViewportFullScreenTest {
    private val undo = UndoRedoManager(EventSystem(), LoggerService().apply { consoleSink = { _, _ -> } })
    private var inFront = listOf("window.hierarchy", "window.console")
    private val broughtBack = mutableListOf<String>()
    private val fullScreen = ViewportFullScreen({ inFront }, { broughtBack += it })

    init {
        EditorViews.windows = object : WindowControls by WindowControls.None {
            override fun toggleFullScreen() = fullScreen.toggle()
        }
    }

    @AfterEach
    fun tearDown() = EditorViews.reset()

    private fun toggle() = EditorActions.run("view.fullscreen", ActionContext())

    private class Edit : Command {
        var applied = 0
        override fun execute() { applied++ }
        override fun undo() { applied-- }
        override fun getDisplayName() = "Edit"
        override fun getTargetName(): String? = null
    }

    @Test
    fun F12_TogglesFullScreen_WithoutAnUndoEntry() {
        val action = EditorActions.get("view.fullscreen")
        assertEquals(GLFW.GLFW_KEY_F12, EditorShortcuts.FULLSCREEN.combo(EditorInputMappings()).key)
        assertEquals(EditorShortcuts.FULLSCREEN, action.shortcut)
        assertTrue(action.inPlay, "F12 also works while the game runs")
        toggle()
        assertTrue(fullScreen.on)
        assertEquals(0, undo.getUndoCount(), "no Undo entry")
        toggle()
        assertFalse(fullScreen.on)
        assertEquals(0, undo.getUndoCount())
    }

    @Test
    fun UndoAndRedo_UndoTheEdit_NotTheFullScreen_AndKeepRedo() {
        val edit = Edit()
        undo.executeCommand(edit)
        toggle()
        undo.undo()
        assertEquals(0, edit.applied, "Ctrl+Z undoes the edit, not the full screen")
        assertTrue(fullScreen.on, "full screen stays on")
        toggle()
        assertEquals(1, undo.getRedoCount(), "toggling full screen keeps Redo")
        undo.redo()
        assertEquals(1, edit.applied)
    }

    @Test
    fun LeavingFullScreen_BringsTheWindowsInFrontBackOnce_ThenTheOneShownMeanwhile() {
        fullScreen.onWindowShown("window.profiler")
        fullScreen.beforeFrame()
        fullScreen.toggle()
        fullScreen.beforeFrame()
        inFront = emptyList()
        fullScreen.onWindowShown("window.script_editor")
        fullScreen.beforeFrame()
        assertTrue(broughtBack.isEmpty())
        fullScreen.toggle()
        repeat(3) { fullScreen.beforeFrame() }
        assertEquals(listOf("window.hierarchy", "window.console", "window.script_editor"), broughtBack)
    }
}
