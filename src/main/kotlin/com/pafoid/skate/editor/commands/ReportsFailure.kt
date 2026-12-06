package com.pafoid.skate.editor.commands

import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.systems.UndoRedoManager

/**
 * A command whose failure the user must see (EDT-10). When it fails, [UndoRedoManager]
 * [UndoRedoManager] publishes an
 * [EditorError] with [errorTitleKey] and [getFailureReason].
 */
interface ReportsFailure : ExecutionTrackedCommand {
    val errorTitleKey: String
}
