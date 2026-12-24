package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import com.pafoid.skate.editor.operations.AssetOps
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.editor.operations.succeeded
import com.pafoid.skate.editor.systems.UndoRedoManager
import io.mockk.mockk
import java.io.File

internal fun executed(execute: (Command) -> Unit, command: Command): Boolean {
    execute(command)
    return (command as? ExecutionTrackedCommand)?.wasSuccessful() != false
}

internal fun configSave(history: UndoRedoManager): (File, String) -> Boolean {
    val session = EditorSession(mockk(relaxed = true), mockk(relaxed = true), history)
    return { file, text -> AssetOps.saveConfigFile.runInEditor(session, AssetOps.ConfigFile(null, text, file)).succeeded }
}
