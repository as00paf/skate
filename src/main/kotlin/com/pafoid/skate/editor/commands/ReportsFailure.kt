package com.pafoid.skate.editor.commands

import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.systems.UndoRedoManager

interface ReportsFailure : ExecutionTrackedCommand {
    val errorTitleKey: String

    fun undoFailure(): String? = null
}
