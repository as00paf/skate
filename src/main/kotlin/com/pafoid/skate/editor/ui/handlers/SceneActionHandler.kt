package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.project.CloseAllScenesCommand
import com.pafoid.skate.editor.commands.project.CloseOtherScenesCommand
import com.pafoid.skate.editor.commands.project.CloseSceneCommand
import com.pafoid.skate.editor.commands.project.DuplicateSceneAsTestCommand
import com.pafoid.skate.editor.commands.project.OpenSceneFileCommand
import com.pafoid.skate.editor.commands.project.ProjectSceneList
import com.pafoid.skate.editor.commands.project.ReopenAllScenesCommand
import com.pafoid.skate.editor.commands.project.SetSceneTestFlagCommand
import com.pafoid.skate.editor.commands.scene.SwitchSceneCommand
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.events.PlayModeAction
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.events.ViewportAction.TabSelected
import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.gizmos.EditorCameraMemory
import com.pafoid.skate.editor.gizmos.ViewportFraming
import com.pafoid.skate.editor.loading.LoadingOperation
import com.pafoid.skate.editor.loading.LoadingRunner
import com.pafoid.skate.editor.loading.ScenePrefetch
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.editor.loading.uploadPrefetched
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.SaveOps
import com.pafoid.skate.editor.operations.SceneOps
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.editor.systems.PlayModeGuards
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.events.SceneAction.CloseAllRequested
import com.pafoid.skate.engine.events.SceneAction.CloseOthersRequested
import com.pafoid.skate.engine.events.SceneAction.CloseRequested
import com.pafoid.skate.engine.events.SceneAction.CreateRequested
import com.pafoid.skate.engine.events.SceneAction.Created
import com.pafoid.skate.engine.events.SceneAction.DeleteRequested
import com.pafoid.skate.engine.events.SceneAction.OpenCancelled
import com.pafoid.skate.engine.events.SceneAction.OpenFailed
import com.pafoid.skate.engine.events.SceneAction.RenameRequested
import com.pafoid.skate.engine.events.SceneAction.SaveAsRequested
import com.pafoid.skate.engine.events.SceneAction.SaveRequested
import org.lwjgl.system.MemoryUtil
import org.lwjgl.util.tinyfd.TinyFileDialogs
import java.io.File

class SceneActionHandler(
    private val engine: Engine,
    private val projectManager: ProjectManager,
    private val undoRedoManager: UndoRedoManager,
    private val editorCamera: EditorCamera,
    private val loading: LoadingRunner = LoadingRunner(engine.eventSystem, StepExecutor.Jobs(engine.jobSystem)),
    /** The editor's one session (Editor.kt): Save runs the scene.save operation on it. */
    private val session: EditorSession,
    /** Save As: asks where to write the scene; null when cancelled. */
    private val pickSceneFile: (Scene) -> String? = { askSceneFile(engine, it) },
    ) {
    private val logger = engine.logger
    private val eventSystem = engine.eventSystem
    private val sceneManager = engine.sceneManager
    private val serializer = engine.serializer
    private val prefetch = ScenePrefetch({ engine.assetsManager })

    val cameraMemory = EditorCameraMemory(
        camera = { editorCamera.camera },
        transform = { editorCamera.transform },
        projectDir = { projectManager.getProjectDirectory() },
        warn = { logger.logEditor(it, LogLevel.WARN) },
    )

    init {
        eventSystem.subscribe<RenameRequested> { event ->
            handleRenameRequested(event.scene, event.newName)
        }
        eventSystem.subscribe<SaveRequested> { event ->
            handleSaveRequested(event.scene)
        }
        eventSystem.subscribe<SaveAsRequested> { event ->
            handleSaveAsRequested(event.scene)
        }
        eventSystem.subscribe<SceneAction.SetTestRequested> { event ->
            handleSetTestRequested(event.scene, event.test)
        }
        eventSystem.subscribe<SceneAction.DuplicateAsTestRequested> { event ->
            handleDuplicateAsTestRequested(event.scene)
        }
        eventSystem.subscribe<CloseRequested> { event ->
            handleCloseRequested(event.scene)
        }
        eventSystem.subscribe<CloseOthersRequested> { event ->
            handleCloseOthersRequested(event.keepScene)
        }
        eventSystem.subscribe<CloseAllRequested> {
            handleCloseAllRequested()
        }
        eventSystem.subscribe<SceneAction.ReopenAllRequested> { event ->
            handleReopenAllRequested(event.scenes)
        }
        eventSystem.subscribe<CreateRequested> {
            userSceneChange { handleCreateRequested() }
        }
        eventSystem.subscribe<Created> { event ->
            handleSceneCreated(event.scene)
        }
        eventSystem.subscribe<TabSelected> { event ->
            userSceneChange(event.scene) { target -> handleTabSelected(target) }
        }
        eventSystem.subscribe<DeleteRequested> { event ->
            handleDeleteRequested(event.scene)
        }
        eventSystem.subscribe<SceneAction.OpenSceneFile> { event ->
            userSceneChange { handleOpenSceneFile(event.sceneFile) }
        }
        eventSystem.subscribe<SceneAction.Opened> { event ->
            handleOpenSucceeded(event.scene)
        }
        eventSystem.subscribe<OpenCancelled> {
            handleOpenCancelled()
        }
        // Scene files are written in the background; a failed write comes back here, on the main thread.
        eventSystem.subscribe<SceneAction.SaveFailed> { event ->
            eventSystem.publish(EditorError("error.save_scene.title", event.reason))
        }
        eventSystem.subscribe<OpenFailed> { event ->
            handleOpenFailed(event.reason)
        }
        eventSystem.subscribe<SceneAction.Changed> { event ->
            if (sceneManager.currentScene?.isRunning == false) {
                engine.cameraManager.camera = editorCamera.camera
                engine.cameraManager.transform = editorCamera.transform
            }
            // Play's reset publishes Changed for a copy of the same scene: same name, so the camera stays put.
            cameraMemory.switchTo(event.scene.name) { frameAllOnOpen(event.scene) }
        }
        eventSystem.subscribe<SceneAction.Closing> { event ->
            cameraMemory.onClosing(event.scene.name)
        }
        eventSystem.subscribe<ProjectEvent.Closed> {
            cameraMemory.reset()
        }
    }

    private fun userSceneChange(change: () -> Unit) {
        if (engine.runtimePlaying) eventSystem.publish(PlayModeAction.StopThen(change)) else change()
    }

    private fun userSceneChange(scene: Scene, switch: (Scene) -> Unit) = userSceneChange {
        val target = sceneManager.openScenes.firstOrNull { it === scene }
            ?: sceneManager.openScenes.firstOrNull { it.name == scene.name }
        if (target != null && target !== sceneManager.currentScene) switch(target)
    }

    /**
     * The file is read and decoded in the background, and so are its textures and models; they are uploaded over the
     * next frames and the scene opens on the main thread.
     */
    private fun handleOpenSceneFile(sceneFile: File) {
        var decoded: Result<Scene?>? = null
        val operation = LoadingOperation.Builder("loading.open_scene.title", sceneFile.nameWithoutExtension)
            .background("loading.step.read_scene", weight = 2f) { decoded = OpenSceneFileCommand.decode(sceneFile, serializer) }
            .background("loading.step.decode_assets", weight = 2f) {
                decoded?.getOrNull()?.let { scene ->
                    runCatching { prefetch.decode(listOf(scene), serializer.assetPaths) }
                        .onFailure { logger.logEditor("Could not prefetch the scene assets: ${it.message}", LogLevel.WARN) }
                }
            }
            .uploadPrefetched(prefetch)
            .main("loading.step.open_scene") {
                undoRedoManager.executeCommand(OpenSceneFileCommand(sceneFile, serializer, sceneManager, eventSystem, decoded))
                logger.logEditor("Scene file opened: ${sceneFile.name}")
            }
            .build()
        val started = loading.run(operation, onDone = { prefetch.discard() }, onFailed = { error ->
            prefetch.discard()
            logger.logEditor("Opening ${sceneFile.name} failed: ${error.message}", LogLevel.ERROR)
        })
        if (!started) logger.logEditor("Busy loading; ignored opening ${sceneFile.name}", LogLevel.WARN)
    }

    private fun handleRenameRequested(scene: Scene, newName: String) {
        val oldName = scene.name
        if (newName.isBlank() || newName == oldName) return
        // A prefab stage is named after its.prefab; renaming would also save the stage to it.
        if (scene.prefabSource != null) {
            logger.logEditor("Rename is not available for a prefab: rename its .prefab in the Project window", LogLevel.WARN)
            return
        }

        SceneOps.rename.runInEditor(session, SceneOps.Rename(oldName, newName, scene))
        logger.logEditor("Scene rename requested: '$oldName' -> '$newName'")
    }

    private fun handleSaveRequested(scene: Scene) {
        if (!PlayModeGuards.canSaveScene(engine.runtimePlaying)) {
            logger.logEditor("Scene save skipped: stop Play first", LogLevel.WARN)
            return
        }
        SaveOps.saveScene.runInEditor(session, SaveOps.SceneTarget(scene.name, scene))
        logger.logEditor("Scene save requested: ${scene.name}")
    }

    private fun handleSaveAsRequested(scene: Scene) {
        if (!PlayModeGuards.canSaveScene(engine.runtimePlaying)) {
            logger.logEditor("Scene save-as skipped: stop Play first", LogLevel.WARN)
            return
        }
        if (scene.prefabSource != null) {
            logger.logEditor("Save As is not available for a prefab: Save writes its .prefab", LogLevel.WARN)
            return
        }
        val path = pickSceneFile(scene) ?: return
        SceneOps.saveAs.runInEditor(session, SceneOps.SaveAs(scene.name, path, scene))
        logger.logEditor("Scene save-as requested: ${scene.name}")
    }

    private fun handleSetTestRequested(scene: Scene, test: Boolean) {
        val project = projectManager.currentProject ?: return
        val file = ProjectSceneList.sceneFile(project, scene.name)
        if (!ProjectSceneList.lists(project, file)) return
        undoRedoManager.executeCommand(SetSceneTestFlagCommand(project, file, test))
        projectManager.isProjectDirty = true
        logger.logEditor("Scene ${scene.name} test flag: $test")
    }

    private fun handleDuplicateAsTestRequested(scene: Scene) {
        val project = projectManager.currentProject
        if (project == null || !PlayModeGuards.canSaveScene(engine.runtimePlaying)) {
            logger.logEditor("Scene duplicate skipped: no project, or stop Play first", LogLevel.WARN)
            return
        }
        val file = ProjectSceneList.sceneFile(project, scene.name)
        SaveOps.saveScene.runInEditor(session, SaveOps.SceneTarget(scene.name, scene))
        if (!file.exists()) return
        undoRedoManager.executeCommand(DuplicateSceneAsTestCommand(project, file))
        projectManager.isProjectDirty = true
        logger.logEditor("Scene ${scene.name} duplicated as a test scene")
    }

    private fun handleCloseRequested(scene: Scene) {
        val command = CloseSceneCommand(scene, sceneManager)
        undoRedoManager.executeCommand(command)
        logger.logEditor("Scene close requested: ${scene.name}")
    }

    private fun handleCloseOthersRequested(keepScene: Scene) {
        val command = CloseOtherScenesCommand(keepScene, sceneManager, eventSystem)
        undoRedoManager.executeCommand(command)
        logger.logEditor("Close other scenes requested, keeping ${keepScene.name}")
    }

    private fun handleCloseAllRequested() {
        val command = CloseAllScenesCommand(sceneManager, eventSystem)
        undoRedoManager.executeCommand(command)
        logger.logEditor("Close all scenes requested")
    }

    private fun handleReopenAllRequested(scenes: List<Scene>) {
        val command = ReopenAllScenesCommand(sceneManager, eventSystem, scenes)
        undoRedoManager.executeCommand(command)
        logger.logEditor("Reopen all scenes requested")
    }

    private fun handleCreateRequested() {
        val result = SceneOps.create.runInEditor(session, SceneOps.Create())
        if (result is OpResult.Ok) logger.logEditor("Scene create requested: ${result.data}")
    }

    private fun handleSceneCreated(scene: Scene) {
        sceneManager.openScene(scene)
        logger.logEditor("New scene created and saved: ${scene.name}")
    }

    private fun handleOpenSucceeded(scene: Scene) {
        // Stores the previous scene's camera before this one moves it: openScenes publishes Opened before Changed.
        cameraMemory.switchTo(scene.name)
        editorCamera.init(scene)
        // init copies the scene camera's projection; a remembered editor camera wins, else the whole scene is framed.
        cameraMemory.restore(scene.name) { frameAllOnOpen(scene) }
        logger.logEditor("Scene opened from file: ${scene.name}")
    }

    private fun frameAllOnOpen(scene: Scene) {
        editorCamera.frameAll(scene, ViewportFraming.DEFAULT_DIRECTION)
    }

    private fun handleOpenCancelled() {
        logger.logEditor("Scene open cancelled")
    }

    private fun handleOpenFailed(reason: String) {
        logger.logEditor("Scene open failed: $reason", LogLevel.ERROR)
        eventSystem.publish(EditorError("error.open_scene.title", reason))
    }

    private fun handleTabSelected(scene: Scene) {
        val command = SwitchSceneCommand(scene, sceneManager)
        undoRedoManager.executeCommand(command)
    }

    private fun handleDeleteRequested(scene: Scene) {
        SceneOps.delete.runInEditor(session, SceneOps.Delete(scene.name, scene))
        logger.logEditor("Scene delete requested: ${scene.name}")
    }
}

/** The editor's Save As dialog for a scene file. */
private fun askSceneFile(engine: Engine, scene: Scene): String? {
    val filter = MemoryUtil.memUTF8("*.scene")
    val filters = MemoryUtil.memAllocPointer(1)
    filters.put(0, filter)
    return try {
        TinyFileDialogs.tinyfd_saveFileDialog(
            engine.stringManager.getString("dialog.scene.save_as_title"), "${scene.name}.scene", filters,
            engine.stringManager.getString("dialog.scene.filter"),
        )
    } finally {
        MemoryUtil.memFree(filter)
        MemoryUtil.memFree(filters)
    }
}
