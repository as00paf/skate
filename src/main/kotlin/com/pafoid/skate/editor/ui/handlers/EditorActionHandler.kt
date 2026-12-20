package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.assetimport.osm.CityGenerator
import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.loading.LoadingRunner
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.editor.operations.EditorSession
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
    closeGuard: CloseGuard? = null,
    session: EditorSession,
) {
    private val loading = LoadingRunner(engine.eventSystem, StepExecutor.Jobs(engine.jobSystem))
    val sceneActionHandler = SceneActionHandler(engine, projectManager, undoRedoManager, editorCamera, loading, session)
    val projectActionHandler =
        ProjectActionHandler(engine, projectManager, settingsManager, undoRedoManager, stringManager, loading, closeGuard, session)
    val environmentActionHandler = EnvironmentActionHandler(session, engine.eventSystem)
    val consoleActionHandler = ConsoleActionHandler(engine.eventSystem, engine.logger, undoRedoManager)
    val renderGraphActionHandler = RenderGraphActionHandler(engine.eventSystem, undoRedoManager, { engine.renderer.renderGraph }) { engine.sceneManager.currentScene }
    val inputSettingsActionHandler = InputSettingsActionHandler(engine.eventSystem, session)
    val transformActionHandler = TransformActionHandler(engine.eventSystem, session)
    val achievementActionHandler = AchievementActionHandler(engine.eventSystem, session)
    val questActionHandler = QuestActionHandler(engine.eventSystem, session)
    val currencyActionHandler = CurrencyActionHandler(engine.eventSystem, session)
    val weaponActionHandler = WeaponActionHandler(engine.eventSystem, session)
    val placementActionHandler = PlacementActionHandler(engine.eventSystem, session)
    val playChangesActionHandler = PlayChangesActionHandler(engine.eventSystem, undoRedoManager)
    val prefabActionHandler = PrefabActionHandler(engine.eventSystem, session)
    val componentFieldActionHandler = ComponentFieldActionHandler(engine.eventSystem, session)
    val waterActionHandler = WaterActionHandler(engine.eventSystem, session)
    val oceanActionHandler = OceanActionHandler(engine.eventSystem, session, engine.sceneManager) { editorCamera.camera }
    val postProcessActionHandler = PostProcessActionHandler(engine.eventSystem, session)
    val scriptEditorActionHandler = ScriptEditorActionHandler(engine.eventSystem, session)
    val jointActionHandler = JointActionHandler(engine.eventSystem, session)
    val vehicleActionHandler = VehicleActionHandler(engine.eventSystem, session)
    val animatorActionHandler = AnimatorActionHandler(engine.eventSystem, session, engine.systemManager)
    val audioActionHandler = AudioActionHandler(engine.eventSystem, session)
    val materialActionHandler = MaterialActionHandler(
        engine.eventSystem, session, engine.logger,
        projectDir = { projectManager.currentProject?.getProjectFile()?.absoluteFile?.parentFile },
        resolveTexture = engine.assetsManager::getTexture,
        dialogs = TinyMaterialFileDialogs(engine.stringManager),
        resolveModel = engine.assetsManager::loadModel,
    )
    val assetStoreActionHandler = AssetStoreActionHandler(engine.eventSystem, engine.jobSystem, projectManager, session)
    val terrainActionHandler = TerrainActionHandler(
        engine.eventSystem, session, engine.sceneManager, stringManager, engine.logger,
    )
    val cityImportActionHandler = CityImportActionHandler(
        engine.eventSystem, session, engine.serializer, engine.gameObjectManager,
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
    val fractureActionHandler = FractureActionHandler(engine.eventSystem, session, engine.logger, engine.stringManager)
    val aiFilesActionHandler = AiFilesActionHandler(engine.eventSystem, session, engine.logger, engine.stringManager)
    val engineAssetActionHandler = EngineAssetActionHandler(
        engine.eventSystem, session, engine.logger, engine.stringManager,
        projectDir = { projectManager.getProjectDirectory()?.takeIf { projectManager.hasProject() }?.absoluteFile },
        register = { file -> projectManager.assetRegistry()?.register(file) },
        delete = { file -> projectManager.assetRegistry()?.delete(file) ?: file.delete() },
        invalidate = { engine.assetsManager.paths.engineDefaults.invalidate() },
        io = { job -> engine.jobSystem.runIO { job() } },
        main = { job -> engine.jobSystem.runOnMain { job() } },
    )
    val keyBindingsActionHandler = KeyBindingsActionHandler(
        engine.eventSystem, session,
        projectActions = { engine.systemManager.getSystem<InputSystem>()?.projectActions },
    ) { engine.systemManager.getSystem<InputSystem>()?.actionMap }
}