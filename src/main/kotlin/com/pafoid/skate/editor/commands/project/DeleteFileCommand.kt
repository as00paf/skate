package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ChangesProjectFiles
import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.attribution.AttributionLedger
import com.pafoid.skate.engine.assets.attribution.LedgerEntry
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.core.LoggerService
import java.io.File

class DeleteFileCommand(
    private val filePath: String,
    private val logger: LoggerService,
    private val registry: AssetRegistry? = null,
) : ExecutionTrackedCommand, ChangesProjectFiles {

    private var tempFile: File? = null
    private val originalFile = File(filePath)
    private var executeSucceeded = false
    private var failureReason: String? = null
    private var forgottenEntries: List<LedgerEntry> = emptyList()

    override val changedFile: File get() = originalFile

    override fun execute() {
        executeSucceeded = false
        failureReason = null

        if (!originalFile.exists()) {
            failureReason = "file does not exist: ${originalFile.name}"
            logger.logEditor("Delete skipped, file does not exist: ${originalFile.absolutePath}")
            return
        }

        val tmpDir = File(System.getProperty("java.io.tmpdir") ?: System.getProperty("user.home", "."))
        val trashFile = File(tmpDir, ".trash_${originalFile.name}_${System.currentTimeMillis()}")

        val ids = assetIds(originalFile)
        try {
            if (!AssetFileOps.trash(originalFile, trashFile)) {
                failureReason = "could not move to trash"
                logger.logEditor("Failed to delete: ${originalFile.name} — could not move to trash")
                return
            }
            tempFile = trashFile
            executeSucceeded = true
            forgottenEntries = forgetInLedger(ids)
            logger.logEditor("Deleted: ${originalFile.name}")
        } catch (e: Exception) {
            failureReason = e.message ?: "unexpected error during delete"
            logger.logEditor("Failed to delete: ${originalFile.name} — ${e.message}")
        }
    }

    override fun undo() {
        if (!executeSucceeded) {
            return
        }
        val temp = tempFile ?: return
        if (AssetFileOps.restore(temp, originalFile, registry)) {
            registry?.let { reg ->
                runCatching { AttributionLedger.restoreEntries(reg.root, forgottenEntries) }
                    .onFailure { logger.logEditor("Attribution ledger not restored for ${originalFile.name}: ${it.message}") }
            }
            forgottenEntries = emptyList()
            logger.logEditor("Restored: ${originalFile.name}")
        } else if (temp.exists()) {
            val reason = if (originalFile.exists()) ": a new file has its name; the deleted one is ${temp.path}" else ""
            logger.logEditor("Failed to restore: ${originalFile.name}$reason")
        }
    }

    private fun assetIds(file: File): Set<String> {
        if (registry == null) return emptySet()
        val files = if (file.isDirectory) file.walkTopDown().filter { it.isFile && !AssetMeta.isSidecar(it) }.toList() else listOf(file)
        return files.mapNotNull { AssetMeta.read(it)?.guid?.value }.toSet()
    }

    private fun forgetInLedger(ids: Set<String>): List<LedgerEntry> {
        val root = registry?.root ?: return emptyList()
        return try {
            AttributionLedger.forgetAssets(root, ids)
        } catch (e: Exception) {
            logger.logEditor("Attribution ledger not updated after deleting ${originalFile.name}: ${e.message}")
            emptyList()
        }
    }

    override fun wasSuccessful(): Boolean = executeSucceeded

    override fun getFailureReason(): String? = failureReason

    override fun getDisplayName(): String = "Delete ${originalFile.name}"
    override fun getTargetName(): String? = originalFile.name
}
