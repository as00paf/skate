package com.pafoid.skate.editor

import com.pafoid.skate.editor.assetimport.blender.BlenderSync
import com.pafoid.skate.editor.data.EditorInputState
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.data.KeyNames
import com.pafoid.skate.editor.data.ViewportFocusReport
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.imgui.AnimationChoice
import com.pafoid.skate.editor.imgui.DeleteObjectsConfirmation
import com.pafoid.skate.editor.imgui.EditorInteraction
import com.pafoid.skate.editor.imgui.EditorToast
import com.pafoid.skate.editor.imgui.ImGuiLayer
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.components.PlayChangeMarkers
import com.pafoid.skate.editor.loading.LoadingRunner
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.editor.navigation.NavBakes
import com.pafoid.skate.editor.operations.EditorServices
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.NavigationOps
import com.pafoid.skate.editor.operations.SaveOps
import com.pafoid.skate.editor.project.DeleteFileConfirmation
import com.pafoid.skate.editor.project.DiskWatch
import com.pafoid.skate.editor.project.ProjectFilesOnFocus
import com.pafoid.skate.editor.project.ProjectLifecycle
import com.pafoid.skate.editor.project.SceneTabs
import com.pafoid.skate.editor.scripting.code.CodeModuleController
import com.pafoid.skate.editor.systems.ClipboardService
import com.pafoid.skate.editor.systems.CloseGuard
import com.pafoid.skate.editor.systems.DiskConflicts
import com.pafoid.skate.editor.systems.EditorPauseActions
import com.pafoid.skate.editor.systems.EditorResources
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.FoliageSceneSync
import com.pafoid.skate.editor.systems.GameSettingsBinding
import com.pafoid.skate.editor.systems.GameUiViewSystem
import com.pafoid.skate.editor.systems.GizmoSystem
import com.pafoid.skate.editor.systems.OpenProjectWiring
import com.pafoid.skate.editor.systems.PlayMode
import com.pafoid.skate.editor.systems.PlayReplay
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.SceneAutosave
import com.pafoid.skate.editor.systems.SceneEdits
import com.pafoid.skate.editor.systems.SceneObjects
import com.pafoid.skate.editor.systems.SettingsViewportAspectStore
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.systems.UnsavedAssetRegistry
import com.pafoid.skate.editor.systems.UnsavedProject
import com.pafoid.skate.editor.systems.UnsavedScenes
import com.pafoid.skate.editor.systems.afterSceneWrites
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.RenderPassToggles
import com.pafoid.skate.editor.ui.handlers.EditorInputHandler
import com.pafoid.skate.editor.ui.handlers.PlayModeHandler
import com.pafoid.skate.editor.vcs.JGitVcsService
import com.pafoid.skate.editor.vcs.VcsController
import com.pafoid.skate.editor.vcs.VcsRunner
import com.pafoid.skate.editor.vcs.VcsSession
import com.pafoid.skate.editor.vcs.auth.CredentialStores
import com.pafoid.skate.editor.vcs.auth.GitCredentials
import com.pafoid.skate.engine.assets.Assets.Strings.GAME_STRINGS
import com.pafoid.skate.engine.assets.defaults.EngineRoot
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.Window
import com.pafoid.skate.engine.ecs.systems.FoliageSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.input.BindingNames
import com.pafoid.skate.engine.input.PointerSource
import com.pafoid.skate.engine.render.renderer.passes.SelectionOutline
import com.pafoid.skate.engine.ui.replay.ReplayRequestSystem
import java.io.File

class Editor(
    private val engine: Engine,
    projectManager: ProjectManager,
) {
    val settingsManager =
        EditorSettingsManager(engine.serializer, engine.eventSystem, engine.logger, engine.stringManager)
    val clipboardService = ClipboardService(engine.serializer)

    val deleteConfirmation = DeleteObjectsConfirmation()
    val animationChoice = AnimationChoice()
    val deleteFiles = DeleteFileConfirmation(StepExecutor.Jobs(engine.jobSystem))
    val editorInputState = EditorInputState()
    val viewportFocus = ViewportFocusReport()

    init {
        engine.uiAuthoring = true
        Tooltips.enabled = { settingsManager.editorSettings.showTooltips }
        ImGuiStyleManager.uiScale = { settingsManager.editorSettings.fontSize }
        ImGuiStyleManager.appearance = { settingsManager.editorSettings.appearance }
        EditorPauseActions.install(engine.pauseActions)
        GameSettingsBinding.install(engine.eventSystem, engine.gameLocale, engine.logger)
        engine.inputProvider.mouseListener.pointerSource = PointerSource { out ->
            out[0] = imgui.ImGui.getMousePosX()
            out[1] = imgui.ImGui.getMousePosY()
        }
    }

    val undoRedoManager = UndoRedoManager(
        engine.eventSystem,
        engine.logger,
        SceneEdits(engine.sceneManager, engine.eventSystem),
    )

    val editorSession =
        EditorSession(engine, projectManager, undoRedoManager, viewport = SettingsViewportAspectStore(settingsManager))
            .apply { toast = { message, error -> EditorToast.show(message, error = error) } }

    val unsavedAssets = UnsavedAssetRegistry().also { registry ->
        registry.register(
            UnsavedScenes.source({ engine.sceneManager.openScenes }, editorSession::sceneRef) {
                EditorViews.scenes.save(it)
            },
        )
        registry.register(
            UnsavedProject.source(
                name = { projectManager.currentProject?.name },
                dirty = { projectManager.isProjectDirty },
                save = { editorSession.run(SaveOps.saveProject, SaveOps.ProjectTarget()) },
                discard = { projectManager.isProjectDirty = false },
            ),
        )
    }

    val closeGuard = CloseGuard(unsavedAssets, { engine.sceneManager.isWritingScenes }, engine::afterSceneWrites)

    val diskConflicts = DiskConflicts {
        listOf(closeGuard, sceneTabs.closeGuard)
            .filter { it.pending != null && it.unsaved().isEmpty() }
            .forEach { it.saveAll() }
    }

    val playModeHandler = PlayModeHandler(
        engine,
        undoRedoManager,
        projectDir = { projectManager.currentProject?.getProjectFile()?.absoluteFile?.parentFile },
        onInputRecorded = { file ->
            val root = projectManager.currentProject?.getProjectFile()?.absoluteFile?.parentFile
            val shown = root?.let { file.relativeToOrNull(it)?.invariantSeparatorsPath } ?: file.path
            EditorToast.show(engine.stringManager.getString("toast.play.input_recorded", shown))
        },
    ).also {
        it.init()
        PlayChangeMarkers.source = { component, row ->
            val type = component.javaClass.simpleName
            it.playChanges.markedNames(component).any { name ->
                name == row || engine.stringManager.getString("component.$type.$name") == row
            }
        }
    }

    init {
        editorSession.uiHost = EditorWindowHost(engine.stringManager, playModeHandler) { imGuiLayer.keepFocus(it) }
    }

    init {
        engine.systemManager.addSystem(
            GameUiViewSystem(
                view = { settingsManager.editorSettings.gameUiView },
                playing = { playModeHandler.controller.mode != PlayMode.EDIT },
                systems = engine.systemManager,
                drawList = {
                    if (engine.headless) null else engine.renderer.renderResources.renderPasses.geometry.renderer2D.ui
                },
            ),
        )
    }

    private val playReplay = PlayReplay(
        requests = { engine.systemManager.getSystem<ReplayRequestSystem>() },
        options = engine::replayOptions,
        isPlaying = { playModeHandler.mode == PlayMode.PLAYING },
        notify = {
            EditorToast.show(engine.stringManager.format(it.key, it.args), error = it.error)
        },
    )

    val codeModule = CodeModuleController(editorSession)

    val editorInputHandler =
        EditorInputHandler(
            editorInputState, engine, settingsManager, viewportFocus,
            popupOpen = { EditorInteraction.popupOpen },
            textInputActive = { imgui.ImGui.getIO().wantTextInput },
        )
    val editorCamera = EditorCamera(engine, editorInputState) { settingsManager.editorSettings.camera }

    private val loading = LoadingRunner(engine.eventSystem, StepExecutor.Jobs(engine.jobSystem))

    private val autosave = SceneAutosave(
        engine, projectManager, undoRedoManager,
        settings = { settingsManager.editorSettings },
        interacting = { EditorInteraction.active },
    ).apply { mayWrite = editorSession.disk::mayWrite }

    val sceneTabs = SceneTabs(engine, projectManager, editorCamera, editorSession, loading)
        .apply { reportedElsewhere = autosave.isSaving }

    val documentServices = EditorServices(listOf(
        codeModule,
        sceneTabs,
        autosave,
        ProjectLifecycle(
            engine, projectManager, settingsManager, engine.stringManager, loading, closeGuard, editorSession,
            deleteFiles,
        ),
        ProjectFilesOnFocus(
            engine.eventSystem, projectManager::getProjectDirectory, StepExecutor.Jobs(engine.jobSystem),
        ),
    ))

    init {
        documentServices.start()
    }

    val vcsSession = VcsSession(
        projectRoot = { projectManager.currentProject?.getProjectFile()?.absoluteFile?.parentFile },
        runner = VcsRunner.Jobs(engine.jobSystem),
        factory = { JGitVcsService(it) { settingsManager.editorSettings.vcs } },
        credentials = GitCredentials(CredentialStores.platformDefault()),
        settings = { settingsManager.editorSettings.vcs },
    )
    init {
        projectManager.vcsSettings = { settingsManager.editorSettings.vcs }
        projectManager.importCacheBudget = { settingsManager.editorSettings.importCacheMaxBytes }
    }

    init {
        editorSession.disk.ask = diskConflicts::ask
        editorSession.disk.onReloaded = { file ->
            EditorToast.show(engine.stringManager.getString("toast.disk_conflict.reloaded", file.name))
        }
    }

    private val diskWatch = DiskWatch(
        editorSession.disk, StepExecutor.Jobs(engine.jobSystem),
        busy = {
            engine.runtimePlaying || loading.isRunning || vcsSession.state.busy || EditorInteraction.active
        },
    )

    private val vcsController = VcsController(
        engine.eventSystem, undoRedoManager, vcsSession,
        playing = { engine.runtimePlaying },
        unsavedChanges = { closeGuard.mayLoseChanges || projectManager.hasUnsavedSettings },
        projectPath = { projectManager.currentProject?.projectPath },
        logger = engine.logger,
        notify = { key, args -> EditorToast.show(engine.stringManager.getString(key, *args.toTypedArray())) },
    )

    val areaServices = EditorServices(EditorAreaServices.create(engine, projectManager, editorSession) + vcsController)

    init {
        areaServices.start()
    }

    val gizmoSystem = GizmoSystem(engine, settingsManager, undoRedoManager, editorCamera, editorInputState)

    val blenderSync = BlenderSync(engine, projectManager, { settingsManager.editorSettings })

    val imGuiLayer = ImGuiLayer(engine, this, projectManager)

    init {
        EditorViews.engine = engine
        EditorViews.session = editorSession
        EditorViews.windows = imGuiLayer
        EditorViews.play = playModeHandler
        EditorViews.replay = playReplay
        EditorViews.objects = SceneObjects(
            editorSession, clipboardService, { editorCamera.camera }, animationChoice::request,
        ) { objects, scene ->
            objects.forEach { deleteConfirmation.request(it, scene) }
        }
        engine.eventSystem.subscribe<ProjectEvent.Opened> { RenderPassToggles.enableAll(engine.renderer.renderGraph) }
        OpenProjectWiring.subscribe(engine.eventSystem, engine.audioEngine)
        OpenProjectWiring.subscribeReplayVideos(engine.eventSystem, engine.replayVideo)
    }

    fun init(window: Window) {
        KeyNames.strings = engine.stringManager
        EditorShortcuts.mappings = { settingsManager.editorSettings.editorInputMappings }
        engine.cameraManager.camera = editorCamera.camera
        engine.cameraManager.transform = editorCamera.transform

        engine.jobSystem.runIO {
            settingsManager.loadSettings()
            settingsManager.onMsaaChanged = { samples ->
                engine.renderer.resizeFrameBufferWithMsaa(engine.renderer.frameBuffer.width, engine.renderer.frameBuffer.height, samples)
            }
            engine.stringManager.loadStrings(EditorResources.path("strings"))
            engine.stringManager.addStrings(File(EngineRoot.dir, "$GAME_STRINGS/${BindingNames.TABLE}").path)
            engine.gameStrings.addStrings(File(EngineRoot.dir, GAME_STRINGS).path)
            engine.stringManager.setLocale(settingsManager.editorSettings.language)
        }

        imGuiLayer.init(window.windowController)
    }

    fun update(dt: Float) {
        imGuiLayer.stepScript()
        editorInputHandler.updateAlways()
        foliageScenes.sync()
        playModeHandler.update()
        codeModule.update()
        if (engine.sceneManager.currentScene?.isRunning == false) {
            editorInputHandler.update()
            editorCamera.update(dt)
            gizmoSystem.update(dt)
        }
        navBakes.update(engine.sceneManager.currentScene)
        gizmoSystem.drawOverlays()
        blenderSync.update()
        settingsManager.editorSettings.selectionOutline.sanitized().let {
            SelectionOutline.configure(it.widthPx, it.color[0], it.color[1], it.color[2], it.hoverWidthPx, it.hoverOpacity)
        }
        imGuiLayer.update(dt)
        autosave.update()
        diskWatch.update()
    }

    val navBakes = NavigationOps.bakes(
        editorSession,
        queries = { engine.systemManager.getSystem<PhysicsSystem>()?.queries },
        report = { message, e ->
            if (e != null) engine.logger.logError(message, e, source = "editor") else engine.logger.log(message, LoggerService.LogLevel.WARN, source = "editor")
        },
    ).also { NavBakes.shared = it }

    val foliageScenes = FoliageSceneSync(
        foliage = { engine.systemManager.getSystem<FoliageSystem>() },
        currentScene = { engine.sceneManager.currentScene },
        projectDir = projectManager::getProjectDirectory,
    )

    fun destroy() {
        EditorViews.reset()
        areaServices.close()
        documentServices.close()
        playModeHandler.shutdown()
        sceneTabs.cameraMemory.flush()
        imGuiLayer.destroy()
    }
}