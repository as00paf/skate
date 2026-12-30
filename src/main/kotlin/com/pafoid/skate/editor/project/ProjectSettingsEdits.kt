package com.pafoid.skate.editor.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ui.GameSettingsStore

class ProjectSettingsEdits(
    private val undoRedo: UndoRedoManager,
    events: EventSystem,
    private val gameSettings: () -> GameSettingsStore?,
) {
    private val done = ArrayList<Command>()
    private val undone = ArrayList<Command>()
    private var recording = false
    private var savedSinceLastEdit = false
    private var heldStore: GameSettingsStore? = null

    val hasChanges: Boolean get() = done.isNotEmpty()

    init {
        undoRedo.addAppliedListener(::follow)
        events.subscribe<ProjectEvent.Saved> {
            savedSinceLastEdit = true
            writeGameSettings()
        }
        events.subscribe<ProjectEvent.Reloaded> { keep() }
        events.subscribe<ProjectEvent.Closing> { if (savedSinceLastEdit) keep() else cancel() }
    }

    fun record(edits: () -> Unit) {
        heldStore = (heldStore ?: gameSettings())?.also { it.savesHeld = true }
        recording = true
        try {
            edits()
        } finally {
            recording = false
            if (!hasChanges) writeGameSettings()
        }
    }

    fun keep() {
        done.clear()
        undone.clear()
        writeGameSettings()
    }

    fun cancel() {
        val toUndo = done.toList()
        val toForget = undone.toList()
        done.clear()
        undone.clear()
        undoRedo.withdraw(toUndo, toForget)
        writeGameSettings()
    }

    private fun follow(command: Command) {
        when {
            done.remove(command) -> undone += command
            undone.remove(command) -> done += command
            recording -> done += command
            else -> return
        }
        savedSinceLastEdit = false
    }

    private fun writeGameSettings() {
        heldStore?.savesHeld = false
        heldStore = null
    }
}
