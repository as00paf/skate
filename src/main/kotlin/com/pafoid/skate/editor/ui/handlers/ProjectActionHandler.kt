package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.project.LoadLastProjectCommand
import com.pafoid.skate.editor.commands.project.PhysicsRates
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
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.editor.loading.uploadPrefetched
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
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.editor.systems.CloseGuard
import com.pafoid.skate.editor.systems.CloseTarget
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.PreparedProject
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.utils.ExportDetail
import com.pafoid.skate.engine.utils.ExportFailure
import com.pafoid.skate.engine.utils.ExportResult
import com.pafoid.skate.engine.utils.ExportStep
import com.pafoid.skate.engine.utils.ProjectExporter
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import javax.swing.JFileChooser
import javax.swing.UIManager
import javax.swing.filechooser.FileFilter

class ProjectActionHandler(
    private val engine: Engine,
    private val projectManager: ProjectManager,
    private val settingsManager: EditorSettingsManager,
    private val undoRedoManager: UndoRedoManager,
    private val stringManager: StringManager,
    private val loading: LoadingRunner = LoadingRunner(engine.eventSystem, StepExecutor.Jobs(engine.jobSystem)),
    private val closeGuard: CloseGuard? = null,
    /** The editor's one session (Editor.kt): settings edits run their operation on it. */
    private val session: EditorSession,
) {
    private val jobSystem = engine.jobSystem
    private val eventSystem = engine.eventSystem
    private val logger = engine.logger
    private val prefetch = ScenePrefetch({ engine.assetsManager })

    private fun guarded(close: () -> Unit) {
        val guard = closeGuard
        if (guard == null) close() else guard.request(CloseTarget.PROJECT, close)
    }

    private fun openProject(event: OpenProjectRequested) {
        val file = File(event.projectPath)
        openWithLoading(file, { prepared -> ProjectLifecycleOps.open.runInEditor(session, ProjectLifecycleOps.Open(file, prepared)) is OpResult.Ok }) { opened ->
            if (opened) {
                eventSystem.publish(WindowAction.Hide("window.project_wizard"))
                eventSystem.publish(WindowAction.ShowDefault)
                eventSystem.publish(OpenProjectSucceeded(event.projectPath))
            } else {
                eventSystem.publish(OpenProjectFailed(event.projectPath, projectManager.lastError ?: "Failed to open project"))
            }
        }
    }

    /** The last project, or [launchFile] from the launch arguments, behind the loading screen; answers LoadLastProjectFinished. */
    private fun openAtStartup(launchFile: File?) {
        val file = launchFile ?: settingsManager.lastProjectFile()
        if (file == null) {
            undoRedoManager.executeCommand(LoadLastProjectCommand(projectManager, settingsManager))
            eventSystem.publish(ProjectEvent.LoadLastProjectFinished(opened = false))
            return
        }
        val open = { prepared: PreparedProject? ->
            LoadLastProjectCommand(projectManager, settingsManager, prepared, launchFile).also(undoRedoManager::executeCommand).wasSuccessful()
        }
        openWithLoading(file, open) { opened ->
            eventSystem.publish(ProjectEvent.LoadLastProjectFinished(opened))
        }
    }

    /** True from an export request until its result is published (main thread only). */
    private var exportRunning = false
    private var installRunning = false

    init {
        eventSystem.subscribe<OpenProjectRequested> { event ->
            // Opening another project closes this one: unsaved assets are asked about first.
            executeOnMainThread { if (projectManager.hasProject()) guarded { openProject(event) } else openProject(event) }
        }
        eventSystem.subscribe<CreateProjectRequested> { event ->
            executeOnMainThread { createWithLoading(event) }
        }
        // Project Settings and the export dialog: each runs its operation, the same one the CLI and MCP run.
        val ops = ProjectSettingsOps
        fun <A> edit(op: Operation<A>, args: A): OpResult? = if (projectManager.currentProject != null) op.runInEditor(session, args) else null
        eventSystem.subscribe<ProjectEvent.SetGraphicsBackendRequested> { edit(ops.setGraphicsBackend, it.backend) }
        // Export dialog, Game section. An image picked outside the project is copied into Assets/Textures.
        eventSystem.subscribe<ProjectEvent.SetProjectIconRequested> { edit(ops.setIcon, it.iconPath) }
        eventSystem.subscribe<ProjectEvent.SetProjectSplashRequested> { edit(ops.setSplash, ProjectSettingsOps.Splash(it.splashPath, it.seconds)) }
        eventSystem.subscribe<ProjectEvent.SetProjectMetadataRequested> {
            edit(ops.setMetadata, ProjectSettingsOps.Metadata(it.name, it.version, it.description))
        }
        eventSystem.subscribe<ProjectEvent.SetProjectTargetFpsRequested> { edit(ops.setTargetFps, it.fps) }
        eventSystem.subscribe<ProjectEvent.SetProjectPhysicsBackendRequested> { edit(ops.setPhysicsBackend, it.backend) }
        eventSystem.subscribe<ProjectEvent.SetRandomSeedRequested> { edit(ops.setRandomSeed, it.seed) }
        eventSystem.subscribe<ProjectEvent.SetDefaultSceneRequested> { edit(ops.setDefaultScene, it.scenePath) }
        eventSystem.subscribe<ProjectEvent.SetPhysicsRateRequested> { edit(ops.setPhysicsRate, it.stepsPerSecond) }
        eventSystem.subscribe<ProjectEvent.SetPhysicsSolverIterationsRequested> { edit(ops.setSolverIterations, it.iterations) }
        eventSystem.subscribe<ProjectEvent.SetCollisionLayersRequested> { edit(ops.setCollisionLayers, it.table) }
        eventSystem.subscribe<ProjectEvent.SetNetConfigRequested> { edit(ops.setNetConfig, it.config) }
        eventSystem.subscribe<ProjectEvent.SetSteamSettingsRequested> { edit(ops.setSteamSettings, it.settings) }
        eventSystem.subscribe<ProjectEvent.SetOnlineSettingsRequested> { edit(ops.setOnlineSettings, it.settings) }
        eventSystem.subscribe<ProjectEvent.SetAndroidSettingsRequested> { edit(ops.setAndroidSettings, it.settings) }
        eventSystem.subscribe<ProjectEvent.SetPauseMenuEntryShownRequested> {
            edit(ops.setPauseMenuEntryShown, ProjectSettingsOps.PauseEntry(it.entry, it.shown))
        }
        eventSystem.subscribe<ProjectEvent.SetPauseMenuOptionShownRequested> {
            edit(ops.setPauseMenuOptionShown, ProjectSettingsOps.PauseOption(it.option, it.shown))
        }
        eventSystem.subscribe<ProjectEvent.SetGameLanguageRequested> { edit(ops.setGameLanguage, it.locale) }
        // The project's physics rate drives the engine's fixed step while it is open.
        eventSystem.subscribe<ProjectEvent.Opened> { applyPhysicsRate(it.project.physicsFPS) }
        eventSystem.subscribe<ProjectEvent.Created> { applyPhysicsRate(it.project.physicsFPS) }
        eventSystem.subscribe<ProjectEvent.SetGraphicsQualityRequested> { edit(ops.setGraphicsQuality, it.quality) }
        eventSystem.subscribe<ProjectEvent.SetMsaaSamplesRequested> { event ->
            // The window's sample count follows at once (editor only).
            if (edit(ops.setMsaaSamples, event.samples)?.changed == true) settingsManager.onMsaaChanged?.invoke(event.samples)
        }
        eventSystem.subscribe<ProjectEvent.SetTextureQualityRequested> { edit(ops.setTextureQuality, it.quality) }
        eventSystem.subscribe<ProjectEvent.SetShadowQualityRequested> { edit(ops.setShadowQuality, it.quality) }
        eventSystem.subscribe<ProjectEvent.SetLodRequested> { edit(ops.setLod, ProjectSettingsOps.Lod(it.errorScale, it.bias)) }
        eventSystem.subscribe<ProjectEvent.SetFullscreenRequested> {
            edit(ops.setDisplay, ProjectSettingsOps.DisplayMode(fullscreen = it.enabled, vsync = null))
        }
        eventSystem.subscribe<ProjectEvent.SetVsyncRequested> {
            edit(ops.setDisplay, ProjectSettingsOps.DisplayMode(fullscreen = null, vsync = it.enabled))
        }
        val files = ProjectFileOps
        eventSystem.subscribe<CreateFileRequested> { event ->
            val args = ProjectFileOps.Create(ProjectFileOps.Target(event.path), event.isDirectory, event.content)
            publishFileResult(files.create.runInEditor(session, args), event.path, "create")
        }
        eventSystem.subscribe<RenameFileRequested> { event ->
            val args = ProjectFileOps.Rename(ProjectFileOps.Target(event.path), event.newName)
            publishFileResult(files.rename.runInEditor(session, args), event.path, "rename")
        }
        eventSystem.subscribe<MoveFileRequested> { event ->
            val args = ProjectFileOps.Move(ProjectFileOps.Target(event.path), ProjectFileOps.Target(event.targetDir))
            publishFileResult(files.move.runInEditor(session, args), event.path, "move")
        }
        eventSystem.subscribe<DeleteFileRequested> { event ->
            publishFileResult(files.delete.runInEditor(session, ProjectFileOps.Target(event.path)), event.path, "delete")
        }
        eventSystem.subscribe<CloseProjectRequested> {
            executeOnMainThread {
                if (projectManager.hasProject()) {
                    // Unsaved scenes, clips and controllers are asked about first.
                    guarded { if (projectManager.hasProject()) ProjectLifecycleOps.close.runInEditor(session, Unit) }
                }
            }
        }
        eventSystem.subscribe<ProjectEvent.Closed> {
            eventSystem.publish(WindowAction.HideAll)
            eventSystem.publish(WindowAction.Show("window.project_wizard"))
        }
        eventSystem.subscribe<SaveRequested> {
            executeOnMainThread { SaveOps.saveProject.runInEditor(session, Unit) }
        }
        eventSystem.subscribe<LoadLastProjectRequested> { executeOnMainThread { openAtStartup(launchFile = null) } }
        eventSystem.subscribe<ProjectEvent.LaunchProjectRequested> { event -> executeOnMainThread { openAtStartup(event.file) } }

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
                    var exported: ExportResult? = null
                    val args = ExportOps.Export(
                        event.options,
                        save = false,
                        gameJarPath = { settingsManager.editorSettings.gameJarPath },
                        onProgress = { progress ->
                            executeOnMainThread {
                                eventSystem.publish(ProjectEvent.ExportProgressed(progress))
                                tracker?.progress(progress.overall, exportStepKey(progress.step), progress.detail)
                            }
                        },
                        onResult = { exported = it },
                        androidSdkPath = { settingsManager.editorSettings.androidSdkPath },
                        keystorePasswords = event.keystorePasswords,
                        androidFormat = event.androidFormat,
                    )
                    // A failed export is reported through its result; the operation's failure only repeats it.
                    try {
                        ExportOps.export.run(session, args)
                    } catch (_: OpFailure) {
                    }
                    exported ?: error("The export ended without a result")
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

        eventSystem.subscribe<ProjectEvent.InstallAndroidRequested> { event ->
            if (projectManager.currentProject == null || installRunning) return@subscribe
            installRunning = true
            jobSystem.runIO {
                val args = ExportOps.InstallAndroid(event.apk, androidSdkPath = { settingsManager.editorSettings.androidSdkPath })
                val finished = when (val result = runCatching { ExportOps.installAndroid.run(session, args) }.getOrElse { OpResult.Failed(it.message ?: it.javaClass.simpleName) }) {
                    is OpResult.Ok -> ProjectEvent.InstallAndroidFinished(true, (result.data as? JsonObject)?.get("packageId")?.jsonPrimitive?.content.orEmpty())
                    is OpResult.Failed -> ProjectEvent.InstallAndroidFinished(false, result.message)
                }
                executeOnMainThread {
                    installRunning = false
                    eventSystem.publish(finished)
                }
            }
        }
    }

    /**
     * Opens [file] behind the loading screen: the project file and its scenes are read in the background, then
     * [command] opens them on the main thread.
     */
    private fun openWithLoading(
        file: File,
        open: (PreparedProject?) -> Boolean,
        onResult: (Boolean) -> Unit,
    ) {
        var prepared: PreparedProject? = null
        var opened = false
        // Shown at once; the scenes open in one main-thread step, which a small project reached within the delay.
        val operation = LoadingOperation.Builder("loading.open_project.title", file.nameWithoutExtension, showAtOnce = true)
            .background("loading.step.read_project", weight = 2f) { prepared = projectManager.prepareProject(file) }
            .background("loading.step.decode_assets", weight = 2f) {
                // Textures and models decode here, so opening the scenes below only finds them uploaded.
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
                // Without a prepared project the open reads the file again and reports why it failed.
                opened = open(prepared)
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

    private fun createWithLoading(event: CreateProjectRequested) {
        var preparedDir: Result<File>? = null
        var prepared: PreparedProject? = null
        var result: OpResult? = null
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
                result = ProjectLifecycleOps.create.runInEditor(session, ProjectLifecycleOps.Create(event, preparedDir?.getOrNull(), prepared))
            }
            .build()
        val started = loading.run(operation, onDone = {
            prefetch.discard()
            reportCreated(event, result)
        }, onFailed = { error ->
            prefetch.discard()
            logger.logEditor("Could not create project: ${error.message}", LogLevel.ERROR)
            reportCreated(event, null, error.message)
        })
        if (!started) logger.logEditor("Busy loading; ignored creating ${event.name}", LogLevel.WARN)
    }

    private fun reportCreated(event: CreateProjectRequested, result: OpResult?, error: String? = null) {
        if (result is OpResult.Ok) {
            eventSystem.publish(CreateProjectSucceeded(event.name, event.folderPath))
            eventSystem.publish(WindowAction.Hide("window.project_wizard"))
            eventSystem.publish(WindowAction.ShowDefault)
        } else {
            val reason = (result as? OpResult.Failed)?.message ?: error ?: "Failed to create project"
            eventSystem.publish(CreateProjectFailed(event.name, event.folderPath, reason))
        }
    }

    private fun publishFileResult(result: OpResult, affectedPath: String, operation: String) {
        if (result is OpResult.Failed) {
            eventSystem.publish(FileSystemEvent.FileSystemOperationFailed(
                path = affectedPath,
                operation = operation,
                reason = result.message.ifEmpty { "Unknown error" },
            ))
            return
        }
        eventSystem.publish(FileSystemEvent.FileSystemChangedEvent(affectedPath))
    }

    companion object {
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
