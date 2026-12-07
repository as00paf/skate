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

    /**
     * Why the last [undo] failed, or null when it worked (ECS-35). A failed undo must change nothing: [UndoRedoManager]
     * then shows the error and keeps the command undoable. [wasSuccessful] is not used for undo because some commands
     * use it to mean "applied" and return false after an undo that worked.
     */
    fun undoFailure(): String? = null
}
