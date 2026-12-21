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

    @Suppress("unused")
    private val subscribers: List<Any> = listOf(
        ProjectActionHandler(engine, projectManager, settingsManager, undoRedoManager, stringManager, loading, closeGuard, session),
        EnvironmentActionHandler(session, engine.eventSystem),
        ConsoleActionHandler(engine.eventSystem, engine.logger, undoRedoManager),
        RenderGraphActionHandler(engine.eventSystem, undoRedoManager, { engine.renderer.renderGraph }) {
            engine.sceneManager.currentScene
        },
        InputSettingsActionHandler(engine.eventSystem, session),
        TransformActionHandler(engine.eventSystem, session),
        AchievementActionHandler(engine.eventSystem, session),
        QuestActionHandler(engine.eventSystem, session),
        CurrencyActionHandler(engine.eventSystem, session),
        WeaponActionHandler(engine.eventSystem, session),
        PlacementActionHandler(engine.eventSystem, session),
        PlayChangesActionHandler(engine.eventSystem, undoRedoManager),
        PrefabActionHandler(engine.eventSystem, session),
        ComponentFieldActionHandler(engine.eventSystem, session),
        WaterActionHandler(engine.eventSystem, session),
        OceanActionHandler(engine.eventSystem, session, engine.sceneManager) { editorCamera.camera },
        PostProcessActionHandler(engine.eventSystem, session),
        ScriptEditorActionHandler(engine.eventSystem, session),
        JointActionHandler(engine.eventSystem, session),
        VehicleActionHandler(engine.eventSystem, session),
        AnimatorActionHandler(engine.eventSystem, session, engine.systemManager),
        AudioActionHandler(engine.eventSystem, session),
        MaterialActionHandler(
            engine.eventSystem, session, engine.logger,
            projectDir = { projectManager.currentProject?.getProjectFile()?.absoluteFile?.parentFile },
            resolveTexture = engine.assetsManager::getTexture,
            dialogs = TinyMaterialFileDialogs(engine.stringManager),
            resolveModel = engine.assetsManager::loadModel,
        ),
        AssetStoreActionHandler(engine.eventSystem, engine.jobSystem, projectManager, session),
        TerrainActionHandler(
            engine.eventSystem, session, engine.sceneManager, stringManager, engine.logger,
        ),
        CityImportActionHandler(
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
        ),
        FractureActionHandler(engine.eventSystem, session, engine.logger, engine.stringManager),
        AiFilesActionHandler(engine.eventSystem, session, engine.logger, engine.stringManager),
        EngineAssetActionHandler(
            engine.eventSystem, session, engine.logger, engine.stringManager,
            projectDir = { projectManager.getProjectDirectory()?.takeIf { projectManager.hasProject() }?.absoluteFile },
            register = { file -> projectManager.assetRegistry()?.register(file) },
            delete = { file -> projectManager.assetRegistry()?.delete(file) ?: file.delete() },
            invalidate = { engine.assetsManager.paths.engineDefaults.invalidate() },
            io = { job -> engine.jobSystem.runIO { job() } },
            main = { job -> engine.jobSystem.runOnMain { job() } },
        ),
        KeyBindingsActionHandler(
            engine.eventSystem, session,
            projectActions = { engine.systemManager.getSystem<InputSystem>()?.projectActions },
        ) { engine.systemManager.getSystem<InputSystem>()?.actionMap },
    )
}
