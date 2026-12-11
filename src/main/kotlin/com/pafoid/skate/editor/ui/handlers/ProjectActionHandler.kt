package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.systems.CloseGuard
import com.pafoid.skate.editor.systems.CloseTarget
import com.pafoid.skate.editor.commands.project.SetGraphicsBackendCommand
import com.pafoid.skate.editor.commands.project.SetRandomSeedCommand
import com.pafoid.skate.editor.commands.project.SetProjectIconCommand
import com.pafoid.skate.editor.commands.project.SetProjectPhysicsBackendCommand
import com.pafoid.skate.editor.commands.project.SetProjectSplashCommand
import com.pafoid.skate.editor.commands.project.SetProjectTargetFpsCommand
import com.pafoid.skate.editor.commands.project.SetProjectGraphicsQualityCommand
import com.pafoid.skate.editor.commands.project.SetProjectMsaaSamplesCommand
import com.pafoid.skate.editor.commands.project.SetProjectTextureQualityCommand
import com.pafoid.skate.editor.commands.project.SetProjectShadowQualityCommand
import com.pafoid.skate.editor.commands.project.SetProjectLodCommand
import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import com.pafoid.skate.editor.commands.project.CloseProjectCommand
import com.pafoid.skate.editor.commands.project.PhysicsRates
import com.pafoid.skate.editor.commands.project.SetPhysicsSolverIterationsCommand
import com.pafoid.skate.editor.commands.project.SetCollisionLayersCommand
import com.pafoid.skate.editor.commands.project.SetNetConfigCommand
import com.pafoid.skate.editor.commands.project.SetSteamSettingsCommand
import com.pafoid.skate.editor.commands.project.SetDefaultSceneCommand
import com.pafoid.skate.editor.commands.project.SetGameLanguageCommand
import com.pafoid.skate.editor.commands.project.SetPhysicsRateCommand
import com.pafoid.skate.editor.commands.project.CreateFileCommand
import com.pafoid.skate.editor.commands.project.CreateProjectCommand
import com.pafoid.skate.editor.commands.project.DeleteFileCommand
import com.pafoid.skate.editor.commands.project.MoveFileCommand
import com.pafoid.skate.editor.commands.project.LoadLastProjectCommand
import com.pafoid.skate.editor.commands.project.OpenProjectFileCommand
import com.pafoid.skate.editor.commands.project.RenameFileCommand
import com.pafoid.skate.editor.commands.project.SaveProjectCommand
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.events.ProjectEvent.CloseProjectRequested
import com.pafoid.skate.editor.events.ProjectEvent.CreateFileRequested
import com.pafoid.skate.editor.events.ProjectEvent.CreateProjectFailed
import com.pafoid.skate.editor.events.ProjectEvent.CreateProjectRequested
import com.pafoid.skate.editor.events.ProjectEvent.CreateProjectSucceeded
import com.pafoid.skate.editor.events.ProjectEvent.DeleteFileRequested
import com.pafoid.skate.editor.events.ProjectEvent.LoadLastProjectRequested
import com.pafoid.skate.editor.events.ProjectEvent.MoveFileRequested
import com.pafoid.skate.editor.events.ProjectEvent.OpenProjectFailed
import com.pafoid.skate.editor.events.ProjectEvent.OpenProjectRequested
import com.pafoid.skate.editor.events.ProjectEvent.OpenProjectSucceeded
import com.pafoid.skate.editor.events.ProjectEvent.RenameFileRequested
import com.pafoid.skate.editor.events.ProjectEvent.SaveRequested
import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.loading.LoadingOperation
import com.pafoid.skate.editor.loading.LoadingRunner
import com.pafoid.skate.editor.loading.ScenePrefetch
import com.pafoid.skate.editor.loading.uploadPrefetched
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.editor.project.ExportWizard
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.PreparedProject
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.random.resolveSeed
import com.pafoid.skate.engine.utils.ExportDetail
import com.pafoid.skate.engine.utils.ExportFailure
import com.pafoid.skate.engine.utils.ExportResult
import com.pafoid.skate.engine.utils.ExportStep
import com.pafoid.skate.engine.utils.ProjectExporter
import java.io.File
import javax.swing.JFileChooser
import javax.swing.UIManager
import javax.swing.filechooser.FileFilter
import com.pafoid.skate.editor.project.ProjectImages

class ProjectActionHandler(
    private val engine: Engine,
    private val projectManager: ProjectManager,
    private val settingsManager: EditorSettingsManager,
    private val undoRedoManager: UndoRedoManager,
    private val stringManager: StringManager,
    /** Runs project create / open with the loading screen (EDT-56); shared with the scene handler. */
    private val loading: LoadingRunner = LoadingRunner(engine.eventSystem, StepExecutor.Jobs(engine.jobSystem)),
    /** Asks before closing (or switching away from) a project with unsaved assets (EDT-82); null closes at once. */
    private val closeGuard: CloseGuard? = null,
) {
    private val jobSystem = engine.jobSystem
    private val eventSystem = engine.eventSystem
    private val random by lazy { engine.random }
    private val logger = engine.logger
    /** Decodes the opening project's scene assets off the main thread (EDT-117). */
    private val prefetch = ScenePrefetch({ engine.assetsManager })

    /** Runs [close] now, or once the unsaved-assets prompt allows it (EDT-82). */
    private fun guarded(close: () -> Unit) {
        val guard = closeGuard
        if (guard == null) close() else guard.request(CloseTarget.PROJECT, close)
    }

    private fun openProject(event: OpenProjectRequested) {
        val file = File(event.projectPath)
        openWithLoading(file, { OpenProjectFileCommand(projectManager, file, it) }) { opened ->
            if (opened) {
                eventSystem.publish(WindowAction.Hide("window.project_wizard"))
                eventSystem.publish(WindowAction.ShowDefault)
                eventSystem.publish(OpenProjectSucceeded(event.projectPath))
            } else {
                eventSystem.publish(OpenProjectFailed(event.projectPath, projectManager.lastError ?: "Failed to open project"))
            }
        }
    }

    /** True from an export request until its result is published (main thread only). */
    private var exportRunning = false

    init {
        eventSystem.subscribe<OpenProjectRequested> { event ->
            // Opening another project closes this one: unsaved assets are asked about first (EDT-82).
            executeOnMainThread { if (projectManager.hasProject()) guarded { openProject(event) } else openProject(event) }
        }
        eventSystem.subscribe<CreateProjectRequested> { event ->
            executeOnMainThread { createWithLoading(event) }
        }
        eventSystem.subscribe<ProjectEvent.SetGraphicsBackendRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            val command = SetGraphicsBackendCommand(project, event.backend)
            if (!command.isNoOp) undoRedoManager.executeCommand(command)
        }
        // Export dialog, Game section (EDT-91, AST-29).
        eventSystem.subscribe<ProjectEvent.SetProjectIconRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            // An image picked outside the project is copied into Assets/Textures, so the project stays portable.
            val icon = ProjectImages.inProject(project.getProjectDirectory(), event.iconPath)
            SetProjectIconCommand(project, icon).takeUnless { it.isNoOp }?.let { undoRedoManager.executeCommand(it) }
        }
        eventSystem.subscribe<ProjectEvent.SetProjectSplashRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            val splash = ProjectImages.inProject(project.getProjectDirectory(), event.splashPath)
            SetProjectSplashCommand(project, splash, event.seconds).takeUnless { it.isNoOp }?.let { undoRedoManager.executeCommand(it) }
        }
        eventSystem.subscribe<ProjectEvent.SetProjectTargetFpsRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            SetProjectTargetFpsCommand(project, event.fps).takeUnless { it.isNoOp }?.let { undoRedoManager.executeCommand(it) }
        }
        eventSystem.subscribe<ProjectEvent.SetProjectPhysicsBackendRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            SetProjectPhysicsBackendCommand(project, event.backend).takeUnless { it.isNoOp }?.let { undoRedoManager.executeCommand(it) }
        }
        eventSystem.subscribe<ProjectEvent.SetRandomSeedRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            val command = SetRandomSeedCommand(project, event.seed) { random.reseed(resolveSeed(it)) }
            if (!command.isNoOp) undoRedoManager.executeCommand(command)
        }
        eventSystem.subscribe<ProjectEvent.SetDefaultSceneRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            val command = SetDefaultSceneCommand(project, event.scenePath)
            if (!command.isNoOp) undoRedoManager.executeCommand(command)
        }
        eventSystem.subscribe<ProjectEvent.SetPhysicsRateRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            val command = SetPhysicsRateCommand(project, event.stepsPerSecond, ::applyPhysicsRate)
            if (!command.isNoOp) undoRedoManager.executeCommand(command)
        }
        eventSystem.subscribe<ProjectEvent.SetPhysicsSolverIterationsRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            SetPhysicsSolverIterationsCommand(project, event.iterations).takeUnless { it.isNoOp }?.let { undoRedoManager.executeCommand(it) }
        }
        eventSystem.subscribe<ProjectEvent.SetCollisionLayersRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            SetCollisionLayersCommand(project, event.table).takeUnless { it.isNoOp }?.let { undoRedoManager.executeCommand(it) }
        }
        eventSystem.subscribe<ProjectEvent.SetNetConfigRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            SetNetConfigCommand(project, event.config).takeUnless { it.isNoOp }?.let { undoRedoManager.executeCommand(it) }
        }
        eventSystem.subscribe<ProjectEvent.SetSteamSettingsRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            SetSteamSettingsCommand(project, event.settings).takeUnless { it.isNoOp }?.let { undoRedoManager.executeCommand(it) }
        }
        eventSystem.subscribe<ProjectEvent.SetGameLanguageRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            val command = SetGameLanguageCommand(project.name, engine.gameLocale.strings.locale, event.locale, engine.gameLocale::set)
            if (!command.isNoOp) undoRedoManager.executeCommand(command)
        }
        // The project's physics rate drives the engine's fixed step while it is open (EDT-57).
        eventSystem.subscribe<ProjectEvent.Opened> { applyPhysicsRate(it.project.physicsFPS) }
        eventSystem.subscribe<ProjectEvent.Created> { applyPhysicsRate(it.project.physicsFPS) }
        eventSystem.subscribe<ProjectEvent.SetGraphicsQualityRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            val command = SetProjectGraphicsQualityCommand(project, event.quality)
            if (!command.isNoOp) undoRedoManager.executeCommand(command)
        }
        eventSystem.subscribe<ProjectEvent.SetMsaaSamplesRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            val command = SetProjectMsaaSamplesCommand(project, event.samples)
            if (!command.isNoOp) {
                undoRedoManager.executeCommand(command)
                settingsManager.onMsaaChanged?.invoke(event.samples)
            }
        }
        eventSystem.subscribe<ProjectEvent.SetTextureQualityRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            val command = SetProjectTextureQualityCommand(project, event.quality)
            if (!command.isNoOp) undoRedoManager.executeCommand(command)
        }
        eventSystem.subscribe<ProjectEvent.SetShadowQualityRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            val command = SetProjectShadowQualityCommand(project, event.quality)
            if (!command.isNoOp) undoRedoManager.executeCommand(command)
        }
        eventSystem.subscribe<ProjectEvent.SetLodRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            val command = SetProjectLodCommand(project, event.errorScale, event.bias)
            if (!command.isNoOp) undoRedoManager.executeCommand(command)
        }
        eventSystem.subscribe<ProjectEvent.SetFullscreenRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            project.fullscreen = event.enabled
        }
        eventSystem.subscribe<ProjectEvent.SetVsyncRequested> { event ->
            val project = projectManager.currentProject ?: return@subscribe
            project.vsync = event.enabled
        }
        eventSystem.subscribe<CreateFileRequested> { event ->
            val command = CreateFileCommand(event.path, event.isDirectory, logger, event.content)
            executeAndPublishOnSuccess(command, event.path, "create")
        }
        eventSystem.subscribe<RenameFileRequested> { event ->
            val command = RenameFileCommand(event.path, event.newName, logger, projectManager.assetRegistry())
            executeAndPublishOnSuccess(command, event.path, "rename")
        }
        eventSystem.subscribe<MoveFileRequested> { event ->
            val command = MoveFileCommand(event.path, event.targetDir, logger, projectManager.assetRegistry())
            executeAndPublishOnSuccess(command, event.path, "move")
        }
        eventSystem.subscribe<DeleteFileRequested> { event ->
            val command = DeleteFileCommand(event.path, logger, projectManager.assetRegistry())
            executeAndPublishOnSuccess(command, event.path, "delete")
        }
        eventSystem.subscribe<CloseProjectRequested> {
            executeOnMainThread {
                if (projectManager.hasProject()) {
                    // EDT-82: unsaved scenes, clips and controllers are asked about first.
                    guarded { if (projectManager.hasProject()) undoRedoManager.executeCommand(CloseProjectCommand(projectManager)) }
                }
            }
        }
        eventSystem.subscribe<ProjectEvent.Closed> {
            eventSystem.publish(WindowAction.HideAll)
            eventSystem.publish(WindowAction.Show("window.project_wizard"))
        }
        eventSystem.subscribe<SaveRequested> {
            executeOnMainThread {
                val command = SaveProjectCommand(projectManager)
                undoRedoManager.executeCommand(command)
            }
        }
        eventSystem.subscribe<LoadLastProjectRequested> {
            executeOnMainThread {
                val file = settingsManager.lastProjectFile()
                if (file == null) {
                    undoRedoManager.executeCommand(LoadLastProjectCommand(projectManager, settingsManager))
                    eventSystem.publish(ProjectEvent.LoadLastProjectFinished(opened = false))
                } else {
                    openWithLoading(file, { LoadLastProjectCommand(projectManager, settingsManager, it) }) { opened ->
                        eventSystem.publish(ProjectEvent.LoadLastProjectFinished(opened))
                    }
                }
            }
        }

        eventSystem.subscribe<ProjectEvent.OpenProjectFileRequested> { event ->
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())

                val fileChooser = JFileChooser()
                fileChooser.fileSelectionMode = JFileChooser.FILES_ONLY
                fileChooser.dialogTitle = stringManager.getString("dialog.open_project")
                fileChooser.addChoosableFileFilter(object : FileFilter() {
                    override fun accept(file: File): Boolean {
                        return file.isDirectory || file.extension in FileType.PROJECT_FILE.extensions
                    }

                    override fun getDescription(): String {
                        return stringManager.getString("dialog.skateproject_filter")
                    }
                })

                val result = fileChooser.showOpenDialog(null)
                if (result == JFileChooser.APPROVE_OPTION) {
                    val projectFile = fileChooser.selectedFile
                    eventSystem.publish(OpenProjectRequested(projectFile.absolutePath))
                }
            } catch (e: Exception) {
                logger.logEditor("Error opening project dialog: ${e.message}", LogLevel.ERROR)
            }
        }

        eventSystem.subscribe<ProjectEvent.ExportRequested> { event ->
            val project = projectManager.currentProject
            if (project == null) {
                // The wizard already shows "saving": always answer so it can leave the busy state.
                eventSystem.publish(ProjectEvent.ExportFinished(ExportResult(File(""), ExportFailure.IO_ERROR, ExportDetail.NO_PROJECT)))
                return@subscribe
            }
            if (exportRunning) return@subscribe // one export at a time into the same folder
            val outputDir = ProjectExporter.outputDir(project, event.options)
            // Save on the main thread so the scene is not serialized while it changes; pack and copy in the background.
            if (!projectManager.saveProject()) {
                eventSystem.publish(ProjectEvent.ExportFinished(ExportResult(outputDir, ExportFailure.SAVE_FAILED)))
                return@subscribe
            }
            exportRunning = true
            // Null while a project or scene is loading: the export still runs, the wizard shows its progress.
            val tracker = loading.track("loading.export.title", project.name)
            jobSystem.runIO {
                // Anything thrown (validation, I/O, OutOfMemoryError while packing) still ends the export.
                val result = try {
                    val locator = ExportWizard.gameJarLocator { settingsManager.editorSettings.gameJarPath }
                    ProjectExporter(logger, gameJarSearch = locator::locate).export(project, event.options) { progress ->
                        executeOnMainThread {
                            eventSystem.publish(ProjectEvent.ExportProgressed(progress))
                            tracker?.progress(progress.overall, exportStepKey(progress.step), progress.detail)
                        }
                    }
                } catch (t: Throwable) {
                    logger.logEditor("Export failed: ${t.message}", LogLevel.ERROR)
                    ExportResult(outputDir, ExportFailure.IO_ERROR, ExportDetail.IO_FAILURE, listOf(t.message ?: t.javaClass.simpleName))
                }
                executeOnMainThread {
                    exportRunning = false
                    tracker?.finish()
                    eventSystem.publish(ProjectEvent.ExportFinished(result))
                }
            }
        }
    }

    /**
     * Opens [file] behind the loading screen (EDT-56): the project file and its scenes are read in the background,
     * then [command] opens them on the main thread. [onResult] gets whether the project opened.
     */
    private fun openWithLoading(
        file: File,
        command: (PreparedProject?) -> ExecutionTrackedCommand,
        onResult: (Boolean) -> Unit,
    ) {
        var prepared: PreparedProject? = null
        var opened = false
        // EDT-171: shown at once; the scenes open in one main-thread step, which a small project reached within the delay.
        val operation = LoadingOperation.Builder("loading.open_project.title", file.nameWithoutExtension, showAtOnce = true)
            .background("loading.step.read_project", weight = 2f) { prepared = projectManager.prepareProject(file) }
            .background("loading.step.decode_assets", weight = 2f) {
                // EDT-117: textures and models decode here, so opening the scenes below only finds them uploaded.
                prepared?.let { ready ->
                    runCatching { prefetch.decode(ready.scenes.scenes, ready.paths) }
                        .onFailure { logger.logEditor("Could not prefetch the scene assets: ${it.message}", LogLevel.WARN) }
                }
            }
            .uploadPrefetched(prefetch)
            .main("loading.step.close_project") {
                // A frame of its own: the open project's dirty scenes are saved here. A failed read keeps it open.
                if (prepared != null && projectManager.hasProject()) projectManager.closeProject()
            }
            .main("loading.step.open_scenes") {
                // Without a prepared project the command reads the file again and reports why it failed.
                val open = command(prepared)
                undoRedoManager.executeCommand(open)
                opened = open.wasSuccessful()
            }
            .build()
        val started = loading.run(operation, onDone = {
            prefetch.discard()
            onResult(opened)
        }, onFailed = { error ->
            prefetch.discard()
            logger.logEditor("Opening ${file.path} failed: ${error.message}", LogLevel.ERROR)
            onResult(false)
        })
        if (!started) logger.logEditor("Busy loading; ignored opening ${file.path}", LogLevel.WARN)
    }

    /**
     * Creates a project behind the loading screen (EDT-56, EDT-111). In the background: folders, engine defaults and
     * the template's files, then the template's scenes and the project file, decoded back, then their textures and
     * models (EDT-117). On the main thread: uploads, closing the open project (its unsaved scenes are saved there, in
     * a step of their own), then opening the new one, which only hands over what the background made.
     */
    private fun createWithLoading(event: CreateProjectRequested) {
        var preparedDir: Result<File>? = null
        var prepared: PreparedProject? = null
        var command: CreateProjectCommand? = null
        val operation = LoadingOperation.Builder("loading.create_project.title", event.name, showAtOnce = true)
            .background("loading.step.copy_assets", weight = 3f) {
                preparedDir = projectManager.prepareProjectFolder(event.name, File(event.folderPath), event.settings)
            }
            .background("loading.step.create_scenes", weight = 2f) {
                // A failure ends the operation here, with its reason (no retry on the main thread).
                val dir = preparedDir?.getOrThrow() ?: error("The project folder was not prepared")
                prepared = projectManager.buildProject(event.name, File(event.folderPath), event.settings, dir).getOrThrow()
            }
            .background("loading.step.decode_assets", weight = 2f) {
                prepared?.let { ready ->
                    runCatching { prefetch.decode(ready.scenes.scenes, ready.paths) }
                        .onFailure { logger.logEditor("Could not prefetch the scene assets: ${it.message}", LogLevel.WARN) }
                }
            }
            .uploadPrefetched(prefetch)
            .main("loading.step.close_project") {
                if (projectManager.hasProject()) projectManager.closeProject()
            }
            .main("loading.step.open_scenes") {
                command = CreateProjectCommand(event, projectManager, preparedDir?.getOrNull(), prepared).also { undoRedoManager.executeCommand(it) }
            }
            .build()
        val started = loading.run(operation, onDone = {
            prefetch.discard()
            reportCreated(event, command)
        }, onFailed = { error ->
            prefetch.discard()
            logger.logEditor("Could not create project: ${error.message}", LogLevel.ERROR)
            reportCreated(event, null, error.message)
        })
        if (!started) logger.logEditor("Busy loading; ignored creating ${event.name}", LogLevel.WARN)
    }

    private fun reportCreated(event: CreateProjectRequested, command: CreateProjectCommand?, error: String? = null) {
        if (command?.wasSuccessful() == true) {
            eventSystem.publish(CreateProjectSucceeded(event.name, event.folderPath))
            eventSystem.publish(WindowAction.Hide("window.project_wizard"))
            eventSystem.publish(WindowAction.ShowDefault)
        } else {
            val reason = command?.getFailureReason() ?: error ?: "Failed to create project"
            eventSystem.publish(CreateProjectFailed(event.name, event.folderPath, reason))
        }
    }

    private fun executeAndPublishOnSuccess(command: ExecutionTrackedCommand, affectedPath: String, operation: String) {
        undoRedoManager.executeCommand(command)
        if (!command.wasSuccessful()) {
            eventSystem.publish(FileSystemEvent.FileSystemOperationFailed(
                path = affectedPath,
                operation = operation,
                reason = command.getFailureReason() ?: "Unknown error"
            ))
            return
        }
        eventSystem.publish(FileSystemEvent.FileSystemChangedEvent(affectedPath))
    }

    companion object {
        /** The loading screen's label of an export step. */
        fun exportStepKey(step: ExportStep): String = "loading.export.step.${step.name.lowercase()}"
    }

    private fun executeOnMainThread(block: () -> Unit) {
        val jobs = jobSystem
        if (jobs.isMainThread()) {
            block()
            return
        }
        jobs.runOnMain {
            block()
        }
    }

    private fun applyPhysicsRate(stepsPerSecond: Int) {
        engine.systemManager.fixedTimeStep = PhysicsRates.fixedStep(stepsPerSecond)
    }
}
