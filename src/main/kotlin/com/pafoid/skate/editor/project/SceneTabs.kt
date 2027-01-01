package com.pafoid.skate.editor.project

import com.pafoid.skate.editor.commands.project.CloseAllScenesCommand
import com.pafoid.skate.editor.commands.project.CloseOtherScenesCommand
import com.pafoid.skate.editor.commands.project.CloseSceneCommand
import com.pafoid.skate.editor.commands.project.OpenSceneFileCommand
import com.pafoid.skate.editor.commands.scene.SwitchSceneCommand
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.gizmos.EditorCameraMemory
import com.pafoid.skate.editor.gizmos.ViewportFraming
import com.pafoid.skate.editor.loading.LoadingOperation
import com.pafoid.skate.editor.loading.LoadingRunner
import com.pafoid.skate.editor.loading.ScenePrefetch
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.editor.loading.uploadPrefetched
import com.pafoid.skate.editor.operations.EditorService
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.EventListeners
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectSettingsOps
import com.pafoid.skate.editor.operations.SaveOps
import com.pafoid.skate.editor.operations.SceneOps
import com.pafoid.skate.editor.systems.CloseGuard
import com.pafoid.skate.editor.systems.CloseTarget
import com.pafoid.skate.editor.systems.PlayModeGuards
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UnsavedAssetRegistry
import com.pafoid.skate.editor.systems.UnsavedScenes
import com.pafoid.skate.editor.systems.afterSceneWrites
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.SceneControls
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.events.SceneAction
import org.lwjgl.system.MemoryUtil
import org.lwjgl.util.tinyfd.TinyFileDialogs
import java.io.File

@Suppress("TooManyFunctions") // one verb per scene command, and the notifications that move the editor camera
class SceneTabs(
    private val engine: Engine,
    private val projectManager: ProjectManager,
    private val editorCamera: EditorCamera,
    private val session: EditorSession,
    private val loading: LoadingRunner = LoadingRunner(engine.eventSystem, StepExecutor.Jobs(engine.jobSystem)),
    private val pickSceneFile: (Scene) -> String? = { askSceneFile(engine, it) },
) : SceneControls, EditorService {
    private val logger = engine.logger
    private val eventSystem = engine.eventSystem
    private val sceneManager = engine.sceneManager
    private val serializer = engine.serializer
    private val undoRedoManager get() = session.undoRedo
    private val prefetch = ScenePrefetch({ engine.assetsManager })
    private val listeners = EventListeners(eventSystem)

    val cameraMemory = EditorCameraMemory(
        camera = { editorCamera.camera },
        transform = { editorCamera.transform },
        projectDir = { projectManager.getProjectDirectory() },
        warn = { logger.logEditor(it, LogLevel.WARN) },
    )

    private var closing: List<Scene> = emptyList()
    val closeGuard = CloseGuard(
        UnsavedAssetRegistry().also { it.register(UnsavedScenes.source({ closing }, session::sceneRef, ::save)) },
        { sceneManager.isWritingScenes },
        engine::afterSceneWrites,
    )

    var reportedElsewhere: (Scene) -> Boolean = { false }

    override fun start() {
        listeners.listen<SceneAction.Created> { onCreated(it.scene) }
        listeners.listen<SceneAction.Opened> { onOpened(it.scene) }
        listeners.listen<SceneAction.SaveFailed> {
            if (!reportedElsewhere(it.scene)) eventSystem.publish(EditorError("error.save_scene.title", it.reason))
        }
        listeners.listen<SceneAction.OpenFailed> { onOpenFailed(it.reason) }
        listeners.listen<SceneAction.Changed> { event ->
            if (!engine.runtimePlaying) {
                engine.cameraManager.camera = editorCamera.camera
                engine.cameraManager.transform = editorCamera.transform
            }
            cameraMemory.switchTo(cameraKey(event.scene)) { frameAllOnOpen(event.scene) }
        }
        listeners.listen<SceneAction.Closing> { cameraMemory.onClosing(cameraKey(it.scene)) }
        listeners.listen<ProjectEvent.Closed> { cameraMemory.reset() }
        EditorViews.scenes = this
    }

    override fun close() {
        listeners.close()
        if (EditorViews.scenes === this) EditorViews.scenes = SceneControls.None
    }

    private fun afterStop(scene: Scene, change: (Scene) -> Unit) = EditorViews.play.afterStop { change(opened(scene)) }

    private fun opened(scene: Scene): Scene = sceneManager.openScenes.firstOrNull { it.uId == scene.uId } ?: scene

    override fun create() = EditorViews.play.afterStop {
        val result = session.run(SceneOps.create, SceneOps.Create())
        if (result is OpResult.Ok) logger.logEditor("Scene create requested: ${result.data}")
    }

    override fun select(scene: Scene) = afterStop(scene) { target ->
        if (target in sceneManager.openScenes && target !== sceneManager.currentScene) {
            undoRedoManager.executeCommand(SwitchSceneCommand(target, sceneManager))
        }
    }

    override fun openFile(file: File) = EditorViews.play.afterStop {
        val target = file.absoluteFile.normalize()
        val open = sceneManager.openScenes.firstOrNull { it.sourceFile == target }
        if (open != null) select(open) else load(file)
    }

    private fun load(file: File) {
        var decoded: Result<Scene?>? = null
        val operation = LoadingOperation.Builder("loading.open_scene.title", file.nameWithoutExtension)
            .background("loading.step.read_scene", weight = 2f) {
                decoded = OpenSceneFileCommand.decode(file, serializer)
            }
            .background("loading.step.decode_assets", weight = 2f) {
                decoded?.getOrNull()?.let { scene ->
                    runCatching { prefetch.decode(listOf(scene), serializer.assetPaths) }
                        .onFailure {
                            logger.logEditor("Could not prefetch the scene assets: ${it.message}", LogLevel.WARN)
                        }
                }
            }
            .uploadPrefetched(prefetch)
            .main("loading.step.open_scene") {
                val open = OpenSceneFileCommand(file, serializer, sceneManager, eventSystem, decoded)
                undoRedoManager.executeCommand(open)
                logger.logEditor("Scene file opened: ${file.name}")
            }
            .build()
        val started = loading.run(operation, onDone = { prefetch.discard() }, onFailed = { error ->
            prefetch.discard()
            logger.logEditor("Opening ${file.name} failed: ${error.message}", LogLevel.ERROR)
        })
        if (!started) logger.logEditor("Busy loading; ignored opening ${file.name}", LogLevel.WARN)
    }

    override fun rename(scene: Scene, newName: String) {
        val oldName = scene.name
        if (newName.isBlank() || newName == oldName) return
        if (scene.prefabSource != null) {
            val why = "Rename is not available for a prefab: rename its .prefab in the Project window"
            logger.logEditor(why, LogLevel.WARN)
            return
        }
        afterStop(scene) {
            session.run(SceneOps.rename, SceneOps.Rename(oldName, newName, it))
            logger.logEditor("Scene rename requested: '$oldName' -> '$newName'")
        }
    }

    private fun canWrite(what: String): Boolean {
        if (PlayModeGuards.canSaveScene(engine.runtimePlaying)) return true
        logger.logEditor("Scene $what skipped: stop Play first", LogLevel.WARN)
        session.toast(engine.stringManager.getString("toast.scene.stop_play_first"), true)
        return false
    }

    override fun save(scene: Scene) {
        if (!canWrite("save")) return
        session.run(SaveOps.saveScene, SaveOps.SceneTarget(scene.name, scene))
        logger.logEditor("Scene save requested: ${scene.name}")
    }

    override fun saveAs(scene: Scene) {
        if (!canWrite("save-as") || isPrefab(scene)) return
        val path = pickSceneFile(scene) ?: return
        session.run(SceneOps.saveAs, SceneOps.SaveAs(scene.name, path, scene, overwrite = true))
        logger.logEditor("Scene save-as requested: ${scene.name}")
    }

    private fun isPrefab(scene: Scene): Boolean {
        val prefab = scene.prefabSource != null
        if (prefab) logger.logEditor("Save As is not available for a prefab: Save writes its .prefab", LogLevel.WARN)
        return prefab
    }

    override fun setTest(scene: Scene, test: Boolean) {
        val target = ProjectSettingsOps.SetSceneTest(scene.sourceFile?.path ?: scene.name, test)
        val result = session.run(ProjectSettingsOps.setSceneTest, target)
        if (result is OpResult.Ok) logger.logEditor("Scene ${scene.name} test flag: $test")
    }

    override fun duplicateAsTest(scene: Scene) {
        if (!canWrite("duplicate")) return
        val result = session.run(SceneOps.duplicateAsTest, SceneOps.DuplicateAsTest(scene.name, scene, open = false))
        if (result is OpResult.Ok) logger.logEditor("Scene ${scene.name} duplicated as a test scene")
    }

    override fun delete(scene: Scene) {
        if (!canWrite("delete")) return
        session.run(SceneOps.delete, SceneOps.Delete(scene.name, scene))
        logger.logEditor("Scene delete requested: ${scene.name}")
    }

    private fun closeTabs(scenes: List<Scene>, close: () -> Unit) {
        if (closeGuard.waitsForWrites) return
        closing = scenes
        closeGuard.request(CloseTarget.SCENES) {
            closing = emptyList()
            close()
        }
    }

    override fun close(scene: Scene) = afterStop(scene) { target ->
        closeTabs(listOf(target)) {
            undoRedoManager.executeCommand(CloseSceneCommand(opened(target), sceneManager))
            logger.logEditor("Scene close requested: ${target.name}")
        }
    }

    override fun closeOthers(keep: Scene) = afterStop(keep) { kept ->
        closeTabs(sceneManager.openScenes.filter { it !== kept }) {
            undoRedoManager.executeCommand(CloseOtherScenesCommand(opened(kept), sceneManager))
            logger.logEditor("Close other scenes requested, keeping ${kept.name}")
        }
    }

    override fun closeAll() = EditorViews.play.afterStop {
        closeTabs(sceneManager.openScenes.toList()) {
            undoRedoManager.executeCommand(CloseAllScenesCommand(sceneManager))
            logger.logEditor("Close all scenes requested")
        }
    }

    private fun onCreated(scene: Scene) {
        sceneManager.openScene(scene)
        logger.logEditor("New scene created and saved: ${scene.name}")
    }

    private fun onOpened(scene: Scene) {
        cameraMemory.switchTo(cameraKey(scene))
        editorCamera.init(scene)
        cameraMemory.restore(cameraKey(scene)) { frameAllOnOpen(scene) }
        logger.logEditor("Scene opened from file: ${scene.name}")
    }

    private fun cameraKey(scene: Scene): String {
        val dir = projectManager.getProjectDirectory()?.absoluteFile?.normalize()
        val file = scene.sourceFile?.takeIf { dir != null && it.startsWith(dir) }
        if (dir == null || file == null) return scene.name
        val path = file.relativeTo(dir).invariantSeparatorsPath
        return if (path == "${ProjectLayout.SCENES_DIR}/${scene.name}.scene") scene.name else path
    }

    private fun frameAllOnOpen(scene: Scene) {
        editorCamera.frameAll(scene, ViewportFraming.DEFAULT_DIRECTION)
    }

    private fun onOpenFailed(reason: String) {
        logger.logEditor("Scene open failed: $reason", LogLevel.ERROR)
        eventSystem.publish(EditorError("error.open_scene.title", reason))
    }
}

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
