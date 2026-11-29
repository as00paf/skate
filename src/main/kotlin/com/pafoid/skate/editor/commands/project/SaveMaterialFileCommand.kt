package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ReportsFailure
import java.io.File

/**
 * Applies the `.skmat` file inspector's edits: writes [text] to [file], then [reload]s the objects linked to
 * it, on execute and on undo, so the scene always shows what the file holds. A failed write opens the error dialog.
 */
class SaveMaterialFileCommand(
    private val file: File,
    text: String,
    private val reload: () -> Unit,
) : ReportsFailure {
    private val write = SaveConfigFileCommand(file, text)

    override val errorTitleKey = "error.save_material.title"

    override fun execute() {
        write.execute()
        if (write.wasSuccessful()) reload()
    }

    override fun undo() {
        if (!write.wasSuccessful()) return
        write.undo()
        reload()
    }

    override fun wasSuccessful(): Boolean = write.wasSuccessful()
    override fun getFailureReason(): String? = write.getFailureReason()
    override fun getDisplayName(): String = "Edit Material ${file.name}"
    override fun getTargetName(): String? = file.name
}
