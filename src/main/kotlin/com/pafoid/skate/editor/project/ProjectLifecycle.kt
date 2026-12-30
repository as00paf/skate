package com.pafoid.skate.editor.project

import com.pafoid.skate.editor.commands.ChangesProjectFiles
import com.pafoid.skate.editor.commands.project.LoadLastProjectCommand
import com.pafoid.skate.editor.commands.project.PhysicsRates
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.loading.LoadingOperation
import com.pafoid.skate.editor.loading.LoadingRunner
import com.pafoid.skate.editor.loading.ScenePrefetch
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.editor.loading.uploadPrefetched
import com.pafoid.skate.editor.operations.EditorService
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.ExportOps
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.ProjectFileOps
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ProjectSettingsOps
import com.pafoid.skate.editor.operations.SaveOps
import com.pafoid.skate.editor.operations.changed
import com.pafoid.skate.editor.systems.CloseGuard
import com.pafoid.skate.editor.systems.CloseTarget
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.PreparedProject
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.afterSceneWrites
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.ProjectControls
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.ExportCancellation
import com.pafoid.skate.engine.utils.ExportDetail
import com.pafoid.skate.engine.utils.ExportFailure
import com.pafoid.skate.engine.utils.ExportOptions
import com.pafoid.skate.engine.utils.ExportResult
import com.pafoid.skate.engine.utils.ExportStep
import com.pafoid.skate.engine.utils.ProjectExporter
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import javax.swing.JFileChooser
import javax.swing.UIManager
import javax.swing.filechooser.FileFilter

@Suppress("TooManyFunctions", "LongParameterList") // one verb per project command; the editor's project services
class ProjectLifecycle(
    private val engine: Engine,
    private val projectManager: ProjectManager,
    private val settingsManager: EditorSettingsManager,
    private val stringManager: StringManager,
    private val loading: LoadingRunner = LoadingRunner(engine.eventSystem, StepExecutor.Jobs(engine.jobSystem)),
    private val closeGuard: CloseGuard? = null,
    private val session: EditorSession,
    private val deleteFiles: DeleteFileConfirmation = DeleteFileConfirmation(StepExecutor.Jobs(engine.jobSystem)),
) : ProjectControls, EditorService {
    private val jobSystem = engine.jobSystem
    private val eventSystem = engine.eventSystem
    private val logger = engine.logger
    private val prefetch = ScenePrefetch({ engine.assetsManager })

    private var runningExport: ExportCancellation? = null
    private var exportTracker: LoadingRunner.Tracker? = null
    private var installRunning = false
    private var sceneSaveFailed = false
    private var reopening = false

    private val onOpened: (ProjectEvent.Opened) -> Unit = { applyPhysicsRate(it.project.physicsFPS) }
    private val onCreated: (ProjectEvent.Created) -> Unit = { applyPhysicsRate(it.project.physicsFPS) }
    private val onReloaded: (ProjectEvent.Reloaded) -> Unit = { applyPhysicsRate(it.project.physicsFPS) }
    private val onClosed: (ProjectEvent.Closed) -> Unit = { if (!reopening) showWizard() }

    private val onSceneSaveFailed: (SceneAction.SaveFailed) -> Unit = { sceneSaveFailed = true }

    override fun start() {
        eventSystem.subscribe(ProjectEvent.Opened::class, onOpened)
        eventSystem.subscribe(ProjectEvent.Created::class, onCreated)
        eventSystem.subscribe(ProjectEvent.Reloaded::class, onReloaded)
        eventSystem.subscribe(ProjectEvent.Closed::class, onClosed)
        eventSystem.subscribe(SceneAction.SaveFailed::class, onSceneSaveFailed)
        session.undoRedo.addAppliedListener { command ->
            if (command is ChangesProjectFiles) {
                eventSystem.publish(FileSystemEvent.FileSystemChangedEvent(command.changedFile.path))
            }
        }
        session.undoRedo.cancelWaitingEdit = deleteFiles::cancelIfLastEdit
        EditorViews.project = this
    }

    override fun close() {
        runningExport?.cancel()
        eventSystem.unsubscribe(ProjectEvent.Opened::class, onOpened)
        eventSystem.unsubscribe(ProjectEvent.Created::class, onCreated)
        eventSystem.unsubscribe(ProjectEvent.Reloaded::class, onReloaded)
        eventSystem.unsubscribe(ProjectEvent.Closed::class, onClosed)
        eventSystem.unsubscribe(SceneAction.SaveFailed::class, onSceneSaveFailed)
        if (EditorViews.project === this) EditorViews.project = ProjectControls.None
    }

    private fun guarded(target: CloseTarget = CloseTarget.PROJECT, proceed: () -> Unit) {
        val guard = closeGuard
        if (guard == null) proceed() else guard.request(target, proceed)
    }

    override fun open(path: String) = onMainThread {
        if (projectManager.hasProject()) guarded { openProject(path) } else openProject(path)
    }

    private fun openProject(path: String) {
        val file = File(path)
        val open = { prepared: PreparedProject? ->
            session.run(ProjectLifecycleOps.open, ProjectLifecycleOps.Open(file, prepared)) is OpResult.Ok
        }
        openWithLoading(file, open) { opened -> if (opened) showEditorWindows() }
    }

    override fun openWithDialog() {
        @Suppress("TooGenericExceptionCaught") // Swing reports a missing look and feel or display in many ways
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
            val chooser = JFileChooser()
            chooser.fileSelectionMode = JFileChooser.FILES_ONLY
            chooser.dialogTitle = stringManager.getString("dialog.open_project")
            chooser.addChoosableFileFilter(object : FileFilter() {
                override fun accept(file: File) = file.isDirectory || file.extension in FileType.PROJECT_FILE.extensions

                override fun getDescription(): String = stringManager.getString("dialog.skateproject_filter")
            })
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) open(chooser.selectedFile.absolutePath)
        } catch (e: Exception) {
            logger.logEditor("Error opening project dialog: ${e.message}", LogLevel.ERROR)
        }
    }

    override fun create(project: NewProject) = onMainThread {
        if (projectManager.hasProject()) guarded { createWithLoading(project) } else createWithLoading(project)
    }

    override fun closeProject() = onMainThread {
        if (!projectManager.hasProject()) return@onMainThread
        guarded { if (projectManager.hasProject()) session.run(ProjectLifecycleOps.close, Unit) }
    }

    override fun save() = onMainThread { session.run(SaveOps.saveProject, SaveOps.ProjectTarget()) }

    override fun openAtStartup(launchFile: File?) = onMainThread {
        val file = launchFile ?: settingsManager.lastProjectFile()
        if (file == null) {
            session.undoRedo.executeCommand(LoadLastProjectCommand(projectManager, settingsManager))
            eventSystem.publish(ProjectEvent.LoadLastProjectFinished(opened = false))
            return@onMainThread
        }
        val open = { prepared: PreparedProject? ->
            LoadLastProjectCommand(projectManager, settingsManager, prepared, launchFile)
                .also(session.undoRedo::executeCommand).wasSuccessful()
        }
        openWithLoading(file, open) { opened -> eventSystem.publish(ProjectEvent.LoadLastProjectFinished(opened)) }
    }

    override fun <A> edit(op: Operation<A>, args: A): OpResult? =
        if (projectManager.currentProject != null) session.run(op, args) else null

    override fun setMsaaSamples(samples: Int) {
        if (edit(ProjectSettingsOps.setMsaaSamples, samples)?.changed == true) {
            settingsManager.onMsaaChanged?.invoke(samples)
        }
    }

    override fun createFile(path: String, isDirectory: Boolean, content: String?) {
        val args = ProjectFileOps.Create(ProjectFileOps.Target(path), isDirectory, content)
        reportFileResult(session.run(ProjectFileOps.create, args), path, "create")
    }

    private fun changeFile(path: String, change: () -> Unit) {
        val changed = File(path).absoluteFile.normalize()
        val holdsOpenScene = engine.sceneManager.openScenes
            .any { (it.prefabSource?.file ?: it.sourceFile)?.absoluteFile?.normalize()?.startsWith(changed) == true }
        if (holdsOpenScene) EditorViews.play.afterStop(change) else change()
    }

    override fun renameFile(path: String, newName: String) = changeFile(path) {
        val args = ProjectFileOps.Rename(ProjectFileOps.Target(path), newName)
        reportFileResult(session.run(ProjectFileOps.rename, args), path, "rename")
    }

    override fun moveFile(path: String, targetDir: String) = changeFile(path) {
        val args = ProjectFileOps.Move(ProjectFileOps.Target(path), ProjectFileOps.Target(targetDir))
        reportFileResult(session.run(ProjectFileOps.move, args), path, "move")
    }

    override fun deleteFile(path: String) {
        val file = File(path)
        val search = AssetUsers.search(session, file) ?: return deleteNow(path)
        deleteFiles.request(
            file, search,
            onSearchFailed = { logger.logEditor("Could not look for the users of ${file.name}: $it", LogLevel.WARN) },
        ) { deleteNow(path) }
    }

    private fun deleteNow(path: String) = changeFile(path) {
        val args = ProjectFileOps.Delete(ProjectFileOps.Target(path), findUsers = false)
        reportFileResult(session.run(ProjectFileOps.delete, args), path, "delete")
    }

    override fun export(options: ExportOptions, keystorePasswords: KeystorePasswords?, androidFormat: AndroidFormat) {
        val project = projectManager.currentProject
        when {
            project == null -> eventSystem.publish(
                ProjectEvent.ExportFinished(ExportResult(File(""), ExportFailure.IO_ERROR, ExportDetail.NO_PROJECT)),
            )
            runningExport != null -> Unit
            else -> guarded(CloseTarget.EXPORT) {
                session.disk.writeProject { startExport(project, options, keystorePasswords, androidFormat) }
            }
        }
    }

    private fun startExport(
        project: Project,
        options: ExportOptions,
        keystorePasswords: KeystorePasswords?,
        androidFormat: AndroidFormat,
    ) {
        val outputDir = ProjectExporter.outputDir(project, options)
        eventSystem.publish(ProjectEvent.ExportStarted(project))
        if (!projectManager.saveProject()) {
            eventSystem.publish(ProjectEvent.ExportFinished(ExportResult(outputDir, ExportFailure.SAVE_FAILED)))
            return
        }
        val cancellation = ExportCancellation()
        runningExport = cancellation
        sceneSaveFailed = false
        val tracker = loading.track("loading.export.title", project.name, onCancel = ::cancelExport)
        exportTracker = tracker
        val finish = { result: ExportResult ->
            runningExport = null
            exportTracker = null
            tracker?.finish()
            eventSystem.publish(ProjectEvent.ExportFinished(result))
        }
        exportAfterSceneWrites(onFailed = { finish(ExportResult(outputDir, ExportFailure.SAVE_FAILED)) }) {
            val args = ExportOps.Export(
                options,
                save = false,
                gameJarPath = { settingsManager.editorSettings.gameJarPath },
                onProgress = { progress ->
                    onMainThread {
                        eventSystem.publish(ProjectEvent.ExportProgressed(progress))
                        val key = progress.waitingFor?.let { EXPORT_WAITING_KEY } ?: exportStepKey(progress.step)
                        tracker?.progress(progress.overall, key, progress.waitingFor ?: progress.detail)
                    }
                },
                androidSdkPath = { settingsManager.editorSettings.androidSdkPath },
                keystorePasswords = keystorePasswords,
                androidFormat = androidFormat,
                cancellation = cancellation,
            )
            val cancelled = ExportResult(outputDir, ExportFailure.CANCELLED)
            val result = if (cancellation.isCancelled) cancelled else runExport(outputDir, args)
            onMainThread { finish(result) }
        }
    }

    override fun cancelExport() = onMainThread {
        val running = runningExport ?: return@onMainThread
        running.cancel()
        exportTracker?.finish()
        eventSystem.publish(ProjectEvent.ExportCancelling)
    }

    private fun exportAfterSceneWrites(onFailed: () -> Unit, inBackground: () -> Unit) {
        engine.afterSceneWrites { if (sceneSaveFailed) onFailed() else jobSystem.runIO { inBackground() } }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun runExport(outputDir: File, args: ExportOps.Export): ExportResult = try {
        var exported: ExportResult? = null
        val withResult = args.copy(onResult = { exported = it })
        try {
            ExportOps.export.run(session, withResult)
        } catch (_: OpFailure) {
        }
        exported ?: error("The export ended without a result")
    } catch (t: Throwable) {
        logger.logEditor("Export failed: ${t.message}", LogLevel.ERROR)
        val reason = t.message ?: t.javaClass.simpleName
        ExportResult(outputDir, ExportFailure.IO_ERROR, ExportDetail.IO_FAILURE, listOf(reason))
    }

    override fun installAndroid(apk: File) {
        if (projectManager.currentProject == null || installRunning) return
        installRunning = true
        jobSystem.runIO {
            val args = ExportOps.InstallAndroid(apk, androidSdkPath = { settingsManager.editorSettings.androidSdkPath })
            val result = runCatching { ExportOps.installAndroid.run(session, args) }
                .getOrElse { OpResult.Failed(it.message ?: it.javaClass.simpleName) }
            val finished = when (result) {
                is OpResult.Ok -> {
                    val packageId = (result.data as? JsonObject)?.get("packageId")?.jsonPrimitive?.content.orEmpty()
                    ProjectEvent.InstallAndroidFinished(true, packageId)
                }
                is OpResult.Failed -> ProjectEvent.InstallAndroidFinished(false, result.message)
            }
            onMainThread {
                installRunning = false
                eventSystem.publish(finished)
            }
        }
    }

    private fun openWithLoading(file: File, open: (PreparedProject?) -> Boolean, onResult: (Boolean) -> Unit) {
        var prepared: PreparedProject? = null
        var opened = false
        val operation = LoadingOperation
            .Builder("loading.open_project.title", file.nameWithoutExtension, showAtOnce = true)
            .background("loading.step.read_project", weight = 2f) { prepared = projectManager.prepareProject(file) }
            .background("loading.step.decode_assets", weight = 2f) { prepared?.let(::prefetchScenes) }
            .uploadPrefetched(prefetch)
            .main("loading.step.close_project") {
                if (prepared != null && projectManager.hasProject()) {
                    reopening = isOpen(file)
                    projectManager.closeProject()
                }
            }
            .main("loading.step.open_scenes") {
                opened = open(prepared)
            }
            .build()
        val started = loading.run(operation, onDone = {
            prefetch.discard()
            onResult(opened)
            endReopening()
        }, onFailed = { error ->
            prefetch.discard()
            logger.logEditor("Opening ${file.path} failed: ${error.message}", LogLevel.ERROR)
            eventSystem.publish(EditorError("error.open_project.title", error.message))
            onResult(false)
            endReopening()
        })
        if (!started) logger.logEditor("Busy loading; ignored opening ${file.path}", LogLevel.WARN)
    }

    private fun isOpen(file: File): Boolean =
        projectManager.currentProject?.getProjectFile()?.absoluteFile?.normalize() == file.absoluteFile.normalize()

    private fun endReopening() {
        if (reopening && !projectManager.hasProject()) showWizard()
        reopening = false
    }

    private fun prefetchScenes(ready: PreparedProject) {
        runCatching { prefetch.decode(ready.scenes.scenes, ready.paths) }
            .onFailure { logger.logEditor("Could not prefetch the scene assets: ${it.message}", LogLevel.WARN) }
    }

    private fun createWithLoading(project: NewProject) {
        var preparedDir: Result<File>? = null
        var prepared: PreparedProject? = null
        var result: OpResult? = null
        val folder = File(project.folderPath)
        val operation = LoadingOperation.Builder("loading.create_project.title", project.name, showAtOnce = true)
            .background("loading.step.copy_assets", weight = 3f) {
                preparedDir = projectManager.prepareProjectFolder(project.name, folder, project.settings)
            }
            .background("loading.step.create_scenes", weight = 2f) {
                val dir = preparedDir?.getOrThrow() ?: error("The project folder was not prepared")
                prepared = projectManager.buildProject(project.name, folder, project.settings, dir).getOrThrow()
            }
            .background("loading.step.decode_assets", weight = 2f) { prepared?.let(::prefetchScenes) }
            .uploadPrefetched(prefetch)
            .main("loading.step.close_project") {
                if (projectManager.hasProject()) projectManager.closeProject()
            }
            .main("loading.step.open_scenes") {
                val args = ProjectLifecycleOps.Create(project, preparedDir?.getOrNull(), prepared)
                result = session.run(ProjectLifecycleOps.create, args)
            }
            .build()
        val started = loading.run(operation, onDone = {
            prefetch.discard()
            if (result is OpResult.Ok) showEditorWindows()
        }, onFailed = { error ->
            prefetch.discard()
            logger.logEditor("Could not create project: ${error.message}", LogLevel.ERROR)
            eventSystem.publish(EditorError("error.create_project.title", error.message))
        })
        if (!started) logger.logEditor("Busy loading; ignored creating ${project.name}", LogLevel.WARN)
    }

    private fun showEditorWindows() {
        EditorViews.windows.hide("window.project_wizard")
        if (!reopening) EditorViews.windows.showDefault()
    }

    private fun showWizard() {
        EditorViews.windows.hideAll()
        EditorViews.windows.show("window.project_wizard")
    }

    private fun reportFileResult(result: OpResult, affectedPath: String, operation: String) {
        if (result is OpResult.Failed) {
            eventSystem.publish(FileSystemEvent.FileSystemOperationFailed(
                path = affectedPath,
                operation = operation,
                reason = result.message.ifEmpty { "Unknown error" },
            ))
        }
    }

    private fun onMainThread(block: () -> Unit) {
        if (jobSystem.isMainThread()) block() else jobSystem.runOnMain { block() }
    }

    private fun applyPhysicsRate(stepsPerSecond: Int) {
        engine.systemManager.fixedTimeStep = PhysicsRates.fixedStep(stepsPerSecond)
    }

    companion object {
        const val EXPORT_WAITING_KEY = "loading.export.waiting"

        fun exportStepKey(step: ExportStep): String = "loading.export.step.${step.name.lowercase()}"
    }
}
