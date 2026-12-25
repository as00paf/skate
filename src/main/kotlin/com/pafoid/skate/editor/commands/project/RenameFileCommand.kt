package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ChangesProjectFiles
import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.core.LoggerService
import java.io.File

class RenameFileCommand(
    private val oldPath: String,
    private val newName: String,
    private val logger: LoggerService,
    private val registry: AssetRegistry? = null,
    private val onMoved: (from: File, to: File) -> Unit = { _, _ -> },
) : ExecutionTrackedCommand, ChangesProjectFiles {

    private val oldFile = File(oldPath)
    private val newFile = File(oldFile.parent, newName)
    private var executeSucceeded = false
    private var failureReason: String? = null

    override val changedFile: File get() = oldFile

    override fun execute() {
        executeSucceeded = false
        failureReason = null

        if (!oldFile.exists()) {
            failureReason = "source does not exist: ${oldFile.name}"
            logger.logEditor("Rename failed: source does not exist: ${oldFile.absolutePath}")
            return
        }

        if (oldFile.parentFile == null) {
            failureReason = "source parent directory not found"
            logger.logEditor("Rename failed: source parent directory not found: ${oldFile.absolutePath}")
            return
        }

        if (oldFile.absolutePath == newFile.absolutePath) {
            failureReason = "source and destination are the same: ${oldFile.name}"
            logger.logEditor("Rename skipped: source and destination are the same for ${oldFile.name}")
            return
        }

        if (newFile.exists()) {
            failureReason = "destination already exists: ${newFile.name}"
            logger.logEditor("Rename failed: destination already exists: ${newFile.absolutePath}")
            return
        }

        val renamed = AssetFileOps.move(oldFile, newFile, registry)
        if (!renamed) {
            failureReason = "rename failed: ${oldFile.name} → $newName"
            logger.logEditor("Rename failed: ${oldFile.name} → $newName")
            return
        }

        executeSucceeded = true
        onMoved(oldFile, newFile)
        logger.logEditor("Renamed: ${oldFile.name} → $newName")
    }

    override fun undo() {
        if (!executeSucceeded || !newFile.exists()) {
            return
        }

        val renamedBack = AssetFileOps.move(newFile, oldFile, registry)
        if (renamedBack) {
            onMoved(newFile, oldFile)
            logger.logEditor("Renamed back: $newName → ${oldFile.name}")
        } else {
            logger.logEditor("Failed to rename back: $newName → ${oldFile.name}")
        }
    }

    override fun wasSuccessful(): Boolean = executeSucceeded

    override fun getFailureReason(): String? = failureReason

    override fun getDisplayName(): String = "Rename ${oldFile.name} → $newName"
    override fun getTargetName(): String? = oldFile.name
}
