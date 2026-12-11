package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event

sealed class UndoRedoAction(eventName: String) : Event(eventName) {
    object Undo : UndoRedoAction("undoredo.undo")

    object Redo : UndoRedoAction("undoredo.redo")

    data class UndoTo(val targetSize: Int) : UndoRedoAction("undoredo.undo_to")

    data class RedoTo(val targetSize: Int) : UndoRedoAction("undoredo.redo_to")

    object ClearHistory : UndoRedoAction("undoredo.clear_history")
}
