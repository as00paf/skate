package com.pafoid.skate.editor.commands.assetstore

import com.pafoid.skate.editor.assetstore.ImportOutcome
import com.pafoid.skate.editor.assetstore.StagedImport
import com.pafoid.skate.editor.assetstore.StoreImportRequest
import com.pafoid.skate.editor.assetstore.StoreImporter
import com.pafoid.skate.editor.commands.AsyncCommand
import com.pafoid.skate.editor.commands.KeepsChangedFiles
import com.pafoid.skate.editor.commands.KeyedCommand
import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.editor.project.OpenSceneFiles
import com.pafoid.skate.engine.assets.meta.AssetMeta
import kotlinx.coroutines.Job
import java.io.File

fun interface ImportRunner {
    fun launch(io: () -> Unit, main: () -> Unit): Job
}

class ImportStoreAssetCommand(
    private val importer: StoreImporter,
    private val request: StoreImportRequest,
    private val runner: ImportRunner,
    private val projectStillOpen: () -> Boolean = { true },
    private val scenes: OpenSceneFiles? = null,
    private val onChange: (ImportStoreAssetCommand, Change) -> Unit = { _, _ -> },
) : AsyncCommand, ReportsFailure, KeyedCommand, KeepsChangedFiles {
    enum class Change { IMPORTED, FAILED, UNDONE }

    override val errorTitleKey = "assetstore.error.import.title"
    override val displayNameKey = "assetstore.command.import"

    @Volatile private var outcome: ImportOutcome? = null

    @Volatile private var metas: List<AssetMeta> = emptyList()

    @Volatile private var failure: String? = null
    @Volatile private var job: Job? = null

    @Volatile var importedFolder: File? = null
        private set
    val title: String get() = request.title

    override var keptFiles: List<File> = emptyList()
        private set

    override fun execute() {
        outcome = null
        failure = null
        var staged: StagedImport? = null
        job = runner.launch(
            io = {
                staged = try {
                    importer.stage(request, metas).also { scenes?.prefetch(it.replaced) }
                } catch (e: Exception) {
                    failure = e.message ?: e.javaClass.simpleName
                    null
                }
            },
            main = {
                staged?.let { s ->
                    if (!projectStillOpen()) {
                        importer.discard(s)
                        failure = "The project changed during the import"
                    } else {
                        scenes?.flushSaves()
                        outcome = try {
                            importer.commit(s).also {
                                importedFolder = it.targetDir
                                metas = it.metas
                            }
                        } catch (e: Exception) {
                            failure = e.message ?: e.javaClass.simpleName
                            null
                        }
                    }
                }
                outcome?.let { scenes?.replaced(it.replaced) }
                onChange(this, if (outcome != null) Change.IMPORTED else Change.FAILED)
            },
        )
    }

    override fun undo() {
        val done = outcome ?: return
        if (!projectStillOpen()) return
        scenes?.flushSaves()
        keptFiles = importer.revert(done, request.ref)
        scenes?.replaced(done.replaced.entries.associate { (old, new) -> new to old })
        outcome = null
        onChange(this, Change.UNDONE)
    }

    override fun getCompletionJob(): Job? = job

    override fun didCompleteSuccessfully(): Boolean = outcome != null

    override fun wasSuccessful(): Boolean = outcome != null

    override fun getFailureReason(): String? = failure

    override fun getDisplayName(): String = displayNameKey

    override fun getTargetName(): String = request.title
}
