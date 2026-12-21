package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.objects.KeepPlayChangesCommand
import com.pafoid.skate.editor.events.PlayChangesAction
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.core.EventSystem

class PlayChangesActionHandler(eventSystem: EventSystem, undoRedoManager: UndoRedoManager) {
    init {
        eventSystem.subscribe<PlayChangesAction.Keep> { event ->
            if (event.changes.isNotEmpty()) undoRedoManager.executeCommand(KeepPlayChangesCommand(event.changes))
        }
    }
}
