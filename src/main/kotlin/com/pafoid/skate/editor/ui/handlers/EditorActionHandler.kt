package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.assetimport.osm.CityGenerator
import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.loading.LoadingRunner
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.editor.systems.CloseGuard
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.environment.EnvironmentActionHandler
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.physics3d.PhysicsBackend

class EditorActionHandler(
    engine: Engine,
    undoRedoManager: UndoRedoManager,
    projectManager: ProjectManager,
    stringManager: StringManager,
    settingsManager: EditorSettingsManager,
    editorCamera: EditorCamera,
    /** Asks before closing the project with unsaved assets (EDT-82). */
    closeGuard: CloseGuard? = null,
) {
    /** One long operation at a time behind the loading screen, whichever handler starts it (EDT-56). */
    private val loading = LoadingRunner(engine.eventSystem, StepExecutor.Jobs(engine.jobSystem))
    val sceneActionHandler = SceneActionHandler(engine, projectManager, undoRedoManager, editorCamera, loading)
    val projectActionHandler =
        ProjectActionHandler(engine, projectManager, settingsManager, undoRedoManager, stringManager, loading, closeGuard)
    val environmentActionHandler = EnvironmentActionHandler(undoRedoManager, engine.eventSystem)
    val consoleActionHandler = ConsoleActionHandler(engine.eventSystem, engine.logger, undoRedoManager)
    val renderGraphActionHandler = RenderGraphActionHandler(engine.eventSystem, undoRedoManager, { engine.renderer.renderGraph }) { engine.sceneManager.currentScene }
    val inputSettingsActionHandler = InputSettingsActionHandler(engine.eventSystem, projectManager, undoRedoManager)
    val scriptEditorActionHandler = ScriptEditorActionHandler(engine.eventSystem, undoRedoManager, engine.logger)
    val jointActionHandler = JointActionHandler(engine.eventSystem, undoRedoManager)
    val animatorActionHandler = AnimatorActionHandler(engine.eventSystem, undoRedoManager, engine.logger, engine.gameObjectManager, engine.systemManager)
    val prefabActionHandler = PrefabActionHandler(engine.eventSystem, undoRedoManager, engine.serializer, engine.sceneManager)
    val componentFieldActionHandler = ComponentFieldActionHandler(engine.eventSystem, undoRedoManager, engine.sceneManager)
    val transformActionHandler = TransformActionHandler(engine.eventSystem, undoRedoManager, engine.sceneManager)
    val audioActionHandler = AudioActionHandler(engine.eventSystem, projectManager, undoRedoManager, engine.audioEngine)
    val waterActionHandler = WaterActionHandler(engine.eventSystem, undoRedoManager, engine.sceneManager)
    val oceanActionHandler = OceanActionHandler(engine.eventSystem, undoRedoManager, engine.sceneManager) { editorCamera.camera }
    val postProcessActionHandler = PostProcessActionHandler(engine.eventSystem, undoRedoManager)
    val materialActionHandler = MaterialActionHandler(
        engine.eventSystem, undoRedoManager, engine.logger,
        projectDir = { projectManager.currentProject?.getProjectFile()?.absoluteFile?.parentFile },
        resolveTexture = engine.assetsManager::getTexture,
        dialogs = TinyMaterialFileDialogs(engine.stringManager),
        resolveModel = engine.assetsManager::loadModel,
    )
    val assetStoreActionHandler = AssetStoreActionHandler(engine.eventSystem, engine.jobSystem, projectManager, undoRedoManager)
    val terrainActionHandler = TerrainActionHandler(
        engine.eventSystem, undoRedoManager, projectManager, engine.sceneManager, stringManager, engine.logger,
    )
    val cityImportActionHandler = CityImportActionHandler(
        engine.eventSystem, undoRedoManager, engine.serializer, engine.gameObjectManager,
        scene = { engine.sceneManager.currentScene?.takeIf { it.prefabSource == null } },
        register = { file -> projectManager.assetRegistry()?.register(file) },
        resolve = engine.sceneManager::resolveReferences,
        generator = {
            projectManager.getProjectDirectory()?.takeIf { projectManager.hasProject() }?.let { CityGenerator(it.absoluteFile, engine.serializer) }
        },
        backend = { projectManager.currentProject?.physicsBackend ?: PhysicsBackend.BULLET },
        io = { job -> engine.jobSystem.runIO { job() } },
        main = { job -> engine.jobSystem.runOnMain { job() } },
        report = { key, args, error ->
            engine.logger.logEditor(engine.stringManager.getString(key, *args.toTypedArray()), if (error) LogLevel.ERROR else LogLevel.INFO)
        },
    )
    val fractureActionHandler = FractureActionHandler(
        engine.eventSystem, undoRedoManager, engine.logger, engine.stringManager,
        loadModel = { file -> engine.assetsManager.loadModelResult(file.absolutePath) },
        reference = { file -> projectManager.assetRegistry()?.register(file)?.value ?: file.path },
        register = { file -> projectManager.assetRegistry()?.register(file) },
        delete = { file -> projectManager.assetRegistry()?.delete(file) ?: file.delete() },
    )
    val engineAssetActionHandler = EngineAssetActionHandler(
        engine.eventSystem, undoRedoManager, engine.logger, engine.stringManager,
        projectDir = { projectManager.getProjectDirectory()?.takeIf { projectManager.hasProject() }?.absoluteFile },
        register = { file -> projectManager.assetRegistry()?.register(file) },
        delete = { file -> projectManager.assetRegistry()?.delete(file) ?: file.delete() },
        invalidate = { engine.assetsManager.paths.engineDefaults.invalidate() },
        io = { job -> engine.jobSystem.runIO { job() } },
        main = { job -> engine.jobSystem.runOnMain { job() } },
    )
    val keyBindingsActionHandler = KeyBindingsActionHandler(
        engine.eventSystem, projectManager, undoRedoManager,
        projectActions = { engine.systemManager.getSystem<InputSystem>()?.projectActions },
    ) { engine.systemManager.getSystem<InputSystem>()?.actionMap }
}