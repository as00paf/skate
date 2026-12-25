package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.Editor
import com.pafoid.skate.editor.commands.project.TestScenes
import com.pafoid.skate.editor.commands.project.sceneFileOf
import com.pafoid.skate.editor.commands.scene.placement.PointerPlace
import com.pafoid.skate.editor.gizmos.GizmoTool
import com.pafoid.skate.editor.gizmos.UiRectGizmo
import com.pafoid.skate.editor.gizmos.WheelGizmo
import com.pafoid.skate.editor.imgui.EditorScenesTabBar
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.PlayModeIndicator
import com.pafoid.skate.editor.imgui.WindowHeader
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.data.UiConstants.TOOLBAR_HEIGHT
import com.pafoid.skate.editor.systems.ScreenshotFolder
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.handlers.ViewportDragDropHandler
import com.pafoid.skate.editor.ui.menus.ViewportContextMenu
import com.pafoid.skate.editor.ui.windows.input.GamepadOverlay
import com.pafoid.skate.editor.ui.windows.viewport.SceneViewport
import com.pafoid.skate.editor.ui.windows.viewport.ViewportOverlays
import com.pafoid.skate.editor.ui.windows.viewport.ViewportRenderer
import com.pafoid.skate.editor.ui.windows.viewport.ViewportToolbar
import com.pafoid.skate.editor.ui.windows.viewport.ViewportToolbarState
import com.pafoid.skate.editor.ui.windows.viewport.WorldLabel
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.random.DEFAULT_RANDOM_SEED
import com.pafoid.skate.engine.ecs.random.resolveSeed
import com.pafoid.skate.engine.input.ViewRect
import imgui.ImGui
import imgui.ImVec2
import imgui.flag.ImGuiFocusedFlags
import imgui.flag.ImGuiHoveredFlags
import imgui.flag.ImGuiMouseButton
import imgui.flag.ImGuiWindowFlags
import org.joml.Vector2f
import java.io.File

class GameViewWindow(
    private val engine: Engine,
    private val editor: Editor,
    private val hasProject: () -> Boolean = { true },
    private val projectDir: () -> File? = { null },
) : EditorWindow("window.game_viewport", true) {
    private val stringManager = engine.stringManager
    private val sceneManager = engine.sceneManager

    private val viewportOverlays = ViewportOverlays(editor.settingsManager, engine.stringManager)

    private val viewportRenderer = ViewportRenderer(
        engine,
        screenshotDir = { ScreenshotFolder.resolve(projectDir()) },
        aspectPreview = { editor.editorSession.viewport.viewportAspect },
        projectAspect = ::projectAspect,
    )
    private val uiRectGizmo = UiRectGizmo(
        viewportRenderer,
        snap = { editor.gizmoSystem.uiSnap },
        selectTool = { editor.gizmoSystem.usingGizmo == GizmoTool.SELECTION_GIZMO },
    ).also { editor.gizmoSystem.uiGizmo = it }
    private val viewportContextMenu = ViewportContextMenu(stringManager) { scene ->
        val camera = editor.editorCamera.camera
        val seed = resolveSeed(EditorViews.session?.project?.randomSeed ?: DEFAULT_RANDOM_SEED)
        PointerPlace.under(engine.inputProvider.screenToRay(camera), scene, seed, flat = camera.isOrthographic)
    }
    private val viewportDragDropHandler = ViewportDragDropHandler(
        viewportRenderer, editor.editorCamera, engine.inputProvider, editor.gizmoSystem, stringManager,
    )
    private val viewportToolbar = ViewportToolbar(
        engine, stringManager, editor.gizmoSystem, editor.playModeHandler.controller,
        helpButton = { size -> WindowHeader.helpButton(stringManager, this, size) },
        state = ViewportToolbarState(
            isFullScreen = { editor.imGuiLayer.fullScreen.on },
            isRecordingInput = { editor.playModeHandler.inputRecorder.isRecording },
            gameUiView = { editor.settingsManager.editorSettings.gameUiView },
            setGameUiView = { view -> editor.settingsManager.update { it.copy(gameUiView = view) } },
            aspect = editor.editorSession.viewport,
            projectAspect = ::projectAspect,
        ),
    )

    override val icon: String = Icons.CUBE
    override val relatedWindows = listOf("window.hierarchy", "window.properties")
    private val sceneViewport = SceneViewport(engine, editor.editorCamera, viewportRenderer, editor.gizmoSystem)

    private val gamepadOverlay = GamepadOverlay(
        engine.assetsManager,
        engine.inputProvider,
        editor.settingsManager,
        stringManager,
        engine.eventSystem
    )
    private val scenesTabBar = EditorScenesTabBar(stringManager)

    private val tempVec2 = ImVec2()

    init {
        sceneViewport.start()
    }

    override fun imgui() {
        val visible = beginWindow(stringManager, ImGuiWindowFlags.NoScrollbar or ImGuiWindowFlags.NoScrollWithMouse or ImGuiWindowFlags.NoTitleBar, closable = false)
        if (!visible) {
            ImGui.end()
            return
        }

        scenesTabBar.render(sceneManager, ::isTestScene)

        val windowSize = getLargestSizeForViewport()
        val windowPos = ImVec2(0f, 25f)

        viewportToolbar.render(windowPos)

        ImGui.setCursorPos(
            windowPos.x + 10f / 2f + ImGui.getStyle().framePaddingX,
            windowPos.y + TOOLBAR_HEIGHT + ImGui.getStyle().framePaddingY
        )

        viewportRenderer.render(windowSize)
        viewportRenderer.updateFramebuffer()
        PlayModeIndicator.drawFrame(
            PlayModeIndicator.mode(engine),
            viewportRenderer.imageScreenPosX, viewportRenderer.imageScreenPosY,
            viewportRenderer.imageSizeX, viewportRenderer.imageSizeY, stringManager,
        )
        if (sceneManager.currentScene == null) renderEmptyState(windowPos)

        if (sceneManager.currentScene?.isRunning != true) {
            viewportContextMenu.render(windowPos, sceneManager.currentScene)
            viewportDragDropHandler.renderDragDropTarget(sceneManager.currentScene)
        }

        uiRectGizmo.render(sceneManager.currentScene)
        val image = viewportRenderer.run { floatArrayOf(imageScreenPosX, imageScreenPosY, imageSizeX, imageSizeY) }
        viewportOverlays.render(image)
        editor.gizmoSystem.wheelGizmo.frontLabel?.let { at ->
            val text = stringManager.getString("vehicle.gizmo.front")
            WorldLabel.draw(text, at, editor.editorCamera.camera, image, WheelGizmo.FRONT_COLOR)
        }

        if (editor.settingsManager.editorSettings.showGamepadOverlay) {
            gamepadOverlay.imgui(
                Vector2f(viewportRenderer.imageScreenPosX, viewportRenderer.imageScreenPosY),
                Vector2f(viewportRenderer.imageSizeX, viewportRenderer.imageSizeY)
            )
        }

        engine.inputProvider.mouseListener.setViewRect(
            ViewRect(
                viewportRenderer.imageScreenPosX, viewportRenderer.imageScreenPosY,
                viewportRenderer.imageSizeX, viewportRenderer.imageSizeY,
            )
        )

        reportFocus()

        val hovered = sceneManager.currentScene?.hoveredGameObject
        if (hovered != null) {
            ImGui.setCursorPos(windowPos.x + 10f, windowPos.y + 20f)
            ImGui.textColored(
                1f,
                1f,
                1f,
                0.5f,
                stringManager.getString("lbl.gameview.picked_id", hovered.uId)
            )
        }

        ImGui.end()
    }

    private fun reportFocus() {
        editor.viewportFocus.trackPointer()
        val hovered = ImGui.isWindowHovered(ImGuiHoveredFlags.RootAndChildWindows)
        if (hovered && ImGui.isMouseClicked(ImGuiMouseButton.Middle)) ImGui.setWindowFocus()
        editor.viewportFocus.report(ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows), hovered)
    }

    private fun renderEmptyState(windowPos: ImVec2) {
        ImGui.setCursorPos(windowPos.x, windowPos.y + TOOLBAR_HEIGHT)
        if (ImGui.beginChild("##viewport_empty", 0f, 0f, false, ImGuiWindowFlags.NoBackground)) {
            when {
                hasProject() -> EmptyState.noScene(stringManager, "empty.viewport.hint")
                else -> EmptyState.noProject(stringManager)
            }
        }
        ImGui.endChild()
    }

    private fun isTestScene(scene: Scene): Boolean {
        val project = editor.editorSession.projects.currentProject ?: return false
        return TestScenes.isTest(project, sceneFileOf(project, scene))
    }

    private fun projectAspect(): Float = editor.editorSession.projects.currentProject?.display?.lockedAspect ?: 0f

    private fun getLargestSizeForViewport(): ImVec2 {
        ImGui.getContentRegionAvail(tempVec2)
        return ImVec2(tempVec2.x, tempVec2.y)
    }
}
