package com.pafoid.skate.editor

import com.pafoid.skate.editor.navigation.NavBakes
import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.editor.systems.FoliageSceneSync
import com.pafoid.skate.engine.ecs.systems.FoliageSystem
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.data.EditorInputState
import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.imgui.EditorToast
import com.pafoid.skate.editor.imgui.ImGuiLayer
import com.pafoid.skate.editor.systems.ClipboardService
import com.pafoid.skate.editor.systems.EditorPauseActions
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.GameSettingsBinding
import com.pafoid.skate.editor.systems.GizmoSystem
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.EditorActionHandler
import com.pafoid.skate.editor.ui.handlers.EditorEventHandler
import com.pafoid.skate.editor.ui.handlers.EditorInputHandler
import com.pafoid.skate.editor.ui.handlers.PlayModeHandler
import com.pafoid.skate.editor.systems.EditorResources
import com.pafoid.skate.editor.ui.handlers.VcsActionHandler
import com.pafoid.skate.editor.vcs.JGitVcsService
import com.pafoid.skate.editor.vcs.VcsRunner
import com.pafoid.skate.editor.vcs.auth.CredentialStores
import com.pafoid.skate.editor.vcs.auth.GitCredentials
import com.pafoid.skate.editor.vcs.VcsSession
import com.pafoid.skate.engine.render.renderer.passes.SelectionOutline
import com.pafoid.skate.engine.assets.Assets.Strings.GAME_STRINGS
import com.pafoid.skate.editor.assetimport.blender.BlenderSync
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.Window
import com.pafoid.skate.engine.input.PointerSource
import com.pafoid.skate.editor.systems.CloseGuard
import com.pafoid.skate.editor.systems.UnsavedScenes
import com.pafoid.skate.editor.systems.UnsavedProject
import com.pafoid.skate.editor.systems.UnsavedAssetRegistry
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.editor.data.ViewportFocusReport
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.Tooltips

class Editor(
    private val engine: Engine,
    projectManager: ProjectManager,
) {
    val settingsManager =
        EditorSettingsManager(engine.serializer, engine.eventSystem, engine.logger, engine.stringManager)
    val clipboardService = ClipboardService(engine.serializer)
    val editorInputState = EditorInputState()
    /** Game Viewport focus/hover, reported by its window and read by the camera input (EDT-73). */
    val viewportFocus = ViewportFocusReport()

    init {
        engine.uiAuthoring = true
        // EDT-57: Show tooltips and UI scale come from the editor settings, read live.
        Tooltips.enabled = { settingsManager.editorSettings.showTooltips }
        ImGuiStyleManager.uiScale = { settingsManager.editorSettings.fontSize }
        ImGuiStyleManager.appearance = { settingsManager.editorSettings.appearance }
        EditorPauseActions.install(engine.pauseActions, engine.eventSystem)
        // The game's language lives in the project's game settings, never in the editor's (GUI-10, EDT-39).
        GameSettingsBinding.install(engine.eventSystem, engine.gameLocale, engine.logger)
        // One pointer for picking, gizmos and runtime UI: ImGui's mouse is in the same desktop space as the
        // viewport image rect (also with multi-viewports); the GLFW cursor is relative to the main window.
        engine.inputProvider.mouseListener.pointerSource = PointerSource { out ->
            out[0] = imgui.ImGui.getMousePosX()
            out[1] = imgui.ImGui.getMousePosY()
        }
    }

    val undoRedoManager = UndoRedoManager(engine.eventSystem, engine.logger)

    /** Documents with unsaved changes, by back end (EDT-82); the close prompt reads it. */
    val unsavedAssets = UnsavedAssetRegistry().also { registry ->
        registry.register(UnsavedScenes.source({ engine.sceneManager.openScenes }) { engine.eventSystem.publish(SceneAction.SaveRequested(it)) })
        registry.register(
            UnsavedProject.source(
                name = { projectManager.currentProject?.name },
                dirty = { projectManager.isProjectDirty },
                save = { projectManager.saveProject() },
                discard = { projectManager.isProjectDirty = false },
            ),
        )
    }

    /** Asks before the project or the editor closes with unsaved assets (EDT-82). */
    val closeGuard = CloseGuard(unsavedAssets)

    /** Play/Pause/Stop/Reset (EDT-45); subscribed before any window so project close always stops Play first. */
    val playModeHandler = PlayModeHandler(engine, undoRedoManager).also { it.init() }

    val editorInputHandler =
        EditorInputHandler(
            clipboardService, undoRedoManager, editorInputState, engine, settingsManager, viewportFocus,
            textInputActive = { imgui.ImGui.getIO().wantTextInput },
        )
    val editorCamera = EditorCamera(engine, editorInputState) { settingsManager.editorSettings.camera }

    val editorActionHandler =
        EditorActionHandler(
            engine,
            undoRedoManager,
            projectManager,
            engine.stringManager,
            settingsManager,
            editorCamera,
            closeGuard,
        )

    /** The project's local Git repository (EDT-60), shared by the branch button, the VCS dialogs and the Git log (EDT-79). */
    val vcsSession = VcsSession(
        projectRoot = { projectManager.currentProject?.getProjectFile()?.absoluteFile?.parentFile },
        runner = VcsRunner.Jobs(engine.jobSystem),
        factory = { JGitVcsService(it) { settingsManager.editorSettings.vcs } },
        // EDT-60 §5: Windows Credential Manager; memory only (with a notice) when it cannot be reached.
        credentials = GitCredentials(CredentialStores.platformDefault()),
        settings = { settingsManager.editorSettings.vcs },
    )
    init {
        projectManager.vcsSettings = { settingsManager.editorSettings.vcs }
    }

    val vcsActionHandler = VcsActionHandler(
        engine.eventSystem, undoRedoManager, vcsSession,
        playing = { engine.runtimePlaying },
        unsavedScenes = { engine.sceneManager.openScenes.any { it.isDirty } },
        projectPath = { projectManager.currentProject?.projectPath },
        notify = { key, args -> EditorToast.show(engine.stringManager.getString(key, *args.toTypedArray())) },
    )

    val gizmoSystem = GizmoSystem(engine, settingsManager, undoRedoManager, editorCamera, editorInputState)

    /** Imports `.blend` files under the project's Assets and re-imports them when saved (AST-19). */
    val blenderSync = BlenderSync(engine, projectManager, { settingsManager.editorSettings })

    val imGuiLayer = ImGuiLayer(engine, this, projectManager)
    val editorEventHandler = EditorEventHandler(engine.eventSystem, imGuiLayer.fullScreen)

    fun init(window: Window) {
        // Menus, tooltips and the Key Bindings window show the live bindings (EDT-10).
        EditorShortcuts.mappings = { settingsManager.editorSettings.editorInputMappings }
        engine.cameraManager.camera = editorCamera.camera
        engine.cameraManager.transform = editorCamera.transform
        editorEventHandler.init()

        engine.jobSystem.runIO {
            settingsManager.loadSettings()
            // Wire the MSAA callback so the editor recreates the scene frame buffer when samples change.
            settingsManager.onMsaaChanged = { samples ->
                engine.renderer.resizeFrameBufferWithMsaa(engine.renderer.frameBuffer.width, engine.renderer.frameBuffer.height, samples)
            }
            engine.stringManager.loadStrings(EditorResources.path("strings")) // jar or src/main/resources (AST-26 NQ1)
            // Runtime UI in the viewport (HUD, showcase, pause menu) has its own strings and locale (GUI-10).
            engine.gameStrings.addStrings(GAME_STRINGS)
            engine.stringManager.setLocale(settingsManager.editorSettings.language)
        }

        imGuiLayer.init(window.windowController)
    }

    fun update(dt: Float) {
        editorInputHandler.updateAlways()
        // EDT-160: the foliage system reads the open scene's density masks and placement caches beside its file.
        foliageScenes.sync()
        // Play/Stop/Reset run here, before any window draws (EDT-45 review N5).
        playModeHandler.update()
        if (engine.sceneManager.currentScene?.isRunning == false) {
            editorInputHandler.update()
            editorCamera.update(dt)
            gizmoSystem.update(dt)
        }
        // EDT-167: bakes run while the editor draws; the overlays (navigation, deformation) show in edit mode and Play.
        navBakes.update(engine.sceneManager.currentScene)
        gizmoSystem.drawOverlays()
        blenderSync.update()
        settingsManager.editorSettings.selectionOutline.sanitized().let {
            SelectionOutline.configure(it.widthPx, it.color[0], it.color[1], it.color[2], it.hoverWidthPx, it.hoverOpacity)
        }
        imGuiLayer.update(dt)
    }

    /** EDT-167: the Navigation inspector's bakes, run off the UI thread; [update] answers their physics queries. */
    val navBakes = NavBakes(
        queries = { engine.systemManager.getSystem<PhysicsSystem>()?.queries },
        paths = { engine.assetsManager.paths },
        setNavData = { nav, guid -> engine.eventSystem.publish(ComponentFieldAction.Set(nav, NavBakes.NAV_DATA, guid)) },
        report = { message, e ->
            if (e != null) engine.logger.logError(message, e, source = "editor") else engine.logger.log(message, LoggerService.LogLevel.WARN, source = "editor")
        },
    ).also { NavBakes.shared = it }

    /** EDT-160: keeps FoliageSystem.scenePath on the current scene's file; a mask paint stroke calls its invalidateMasks(). */
    val foliageScenes = FoliageSceneSync(
        foliage = { engine.systemManager.getSystem<FoliageSystem>() },
        currentScene = { engine.sceneManager.currentScene },
        hasProject = projectManager::hasProject,
    )

    fun destroy() {
        playModeHandler.shutdown()
        // Keep the current scene's editor camera for the next session (EDT-58).
        editorActionHandler.sceneActionHandler.cameraMemory.flush()
        imGuiLayer.destroy()
    }
}