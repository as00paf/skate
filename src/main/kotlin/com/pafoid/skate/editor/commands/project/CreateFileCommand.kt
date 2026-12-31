package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ChangesProjectFiles
import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.core.LoggerService
import java.io.File

class CreateFileCommand(
    private val filePath: String,
    private val isDirectory: Boolean,
    private val logger: LoggerService,
    private val content: String? = null,
    private val write: (File, String) -> Unit = { f, text -> f.writeText(text) },
) : Command, ChangesProjectFiles {

    private val file = File(filePath)
    private var wasCreated = false
    private var keptByUndo = false
    private var executeSucceeded = false
    private var failureReason: String? = null

    override val changedFile: File get() = file

    override fun execute() {
        if (keptByUndo && file.exists()) return
        keptByUndo = false
        executeSucceeded = false
        wasCreated = false
        failureReason = null

        if (file.exists()) {
            failureReason = "path already exists: ${file.name}"
            logger.logEditor("Create skipped, path already exists: ${file.absolutePath}")
            return
        }

        try {
            wasCreated = if (isDirectory) {
                file.mkdirs()
            } else {
                val parent = file.parentFile
                if (parent != null && !parent.exists()) {
                    val parentCreated = parent.mkdirs()
                    if (!parentCreated && !parent.exists()) {
                        failureReason = "failed to create parent directory for: ${file.name}"
                        logger.logEditor("Failed to create parent directory for: ${file.absolutePath}")
                        false
                    } else {
                        file.createNewFile()
                    }
                } else if (parent != null && !parent.isDirectory) {
                    failureReason = "parent is not a directory: ${file.name}"
                    logger.logEditor("Failed to create: ${file.name} — parent is not a directory")
                    false
                } else {
                    file.createNewFile()
                }
            }

            if (!wasCreated) {
                if (failureReason == null) failureReason = "failed to create: ${file.name}"
                logger.logEditor("Failed to create: ${file.name}")
                wasCreated = false
                return
            }

            if (isDirectory && !file.isDirectory) {
                failureReason = "failed to create directory: ${file.name}"
                logger.logEditor("Failed to create directory: ${file.name}")
                wasCreated = false
                return
            }

            if (!isDirectory && !file.isFile) {
                failureReason = "failed to create file: ${file.name}"
                logger.logEditor("Failed to create file: ${file.name}")
                wasCreated = false
                return
            }

            if (!isDirectory && content != null) {
                try {
                    write(file, content)
                } catch (e: Exception) {
                    if (!file.delete()) logger.logEditor("Failed to remove partly created file: ${file.absolutePath}")
                    throw e
                }
            }

            executeSucceeded = true
            logger.logEditor("Created: ${file.name}")
        } catch (e: Exception) {
            failureReason = e.message ?: "unexpected error during create"
            logger.logEditor("Failed to create: ${file.name} — ${e.message}")
            wasCreated = false
            executeSucceeded = false
        }
    }

    override fun undo() {
        if (!wasCreated || !file.exists()) {
            return
        }

        if (isDirectory) {
            val deleted = file.delete()
            if (!deleted) {
                logger.logEditor("Undo skipped for directory creation: ${file.name} is not empty or cannot be removed")
                return
            }
            logger.logEditor("Undo create directory: ${file.name}")
            return
        }

        if (runCatching { file.readText() }.getOrNull() != content.orEmpty()) {
            keptByUndo = true
            logger.logEditor("Undo kept ${file.name}: it was changed after it was created")
            return
        }

        val deleted = file.delete()
        if (deleted) {
            logger.logEditor("Undo create file: ${file.name}")
        } else {
            logger.logEditor("Failed to undo file creation: ${file.name}")
        }
    }

    override fun wasSuccessful(): Boolean = executeSucceeded

    override fun getFailureReason(): String? = failureReason

    override val labelKey: String get() = "command.CreateFileCommand." + if (isDirectory) "folder" else "file"
    override val labelArgs: List<Any> get() = listOf(file.name)
    override fun getTargetName(): String? = file.name
}
