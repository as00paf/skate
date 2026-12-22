package com.pafoid.skate.editor.assetstore

import com.pafoid.skate.editor.commands.assetstore.ImportRunner
import com.pafoid.skate.editor.commands.assetstore.ImportStoreAssetCommand
import com.pafoid.skate.editor.commands.assetstore.ImportStoreAssetCommand.Change
import com.pafoid.skate.editor.events.AssetStoreEvent
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.operations.AssetOps
import com.pafoid.skate.editor.operations.EditorService
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.engine.core.JobSystem

class AssetStoreImports(
    private val session: EditorSession,
    private val runner: ImportRunner,
) : EditorService {
    private val eventSystem get() = session.engine.eventSystem

    private val onClosing: (ProjectEvent.Closing) -> Unit = { event ->
        runCatching { StoreImporter.pruneAllBackups(event.project.getProjectDirectory()) }
    }

    override fun start() {
        eventSystem.subscribe(ProjectEvent.Closing::class, onClosing)
        active = this
    }

    override fun close() {
        if (active === this) active = null
        eventSystem.unsubscribe(ProjectEvent.Closing::class, onClosing)
    }

    fun import(request: StoreImportRequest) {
        val dir = session.projects.getProjectDirectory()?.absoluteFile
        val reason = when {
            dir == null || session.projects.assetRegistry() == null -> "No project is open"
            !StorePaths.isProjectStaging(dir, request.stagingDir) -> "The download belongs to another project"
            else -> null
        }
        if (reason != null) {
            eventSystem.publish(AssetStoreEvent.ImportFinished(request.title, false, reason))
            return
        }
        val result = session.run(AssetOps.importStoreAsset, AssetOps.StoreImport(request, runner, ::onChange))
        if (result is OpResult.Failed) {
            eventSystem.publish(AssetStoreEvent.ImportFinished(request.title, false, result.message))
        }
    }

    private fun onChange(command: ImportStoreAssetCommand, change: Change) {
        if (change != Change.FAILED) {
            eventSystem.publish(FileSystemEvent.FileSystemChangedEvent(command.importedFolder?.path))
            eventSystem.publish(AssetStoreEvent.LedgerChanged)
        }
        when (change) {
            Change.IMPORTED -> eventSystem.publish(AssetStoreEvent.ImportFinished(command.title, true, null))
            Change.FAILED -> {
                eventSystem.publish(AssetStoreEvent.ImportFinished(command.title, false, command.getFailureReason()))
                eventSystem.publish(EditorError(command.errorTitleKey, command.getFailureReason()))
            }
            Change.UNDONE -> Unit
        }
    }

    companion object {
        @Volatile
        var active: AssetStoreImports? = null

        fun jobRunner(jobSystem: JobSystem) = ImportRunner { io, main ->
            jobSystem.runIO {
                io()
                jobSystem.runOnMain { main() }.join()
            }
        }
    }
}
