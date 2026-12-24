package com.pafoid.skate.editor.ui.windows.viewport

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.data.EditorShortcut
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.gizmos.GizmoTool
import com.pafoid.skate.editor.imgui.FullScreenButton
import com.pafoid.skate.editor.imgui.HelpButtonLayout
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.UiConstants.SEPARATOR_SPACING
import com.pafoid.skate.editor.imgui.data.UiConstants.SEPARATOR_WIDTH
import com.pafoid.skate.editor.imgui.data.UiConstants.TOOLBAR_BUTTON_HEIGHT
import com.pafoid.skate.editor.imgui.data.UiConstants.TOOLBAR_BUTTON_SPACING
import com.pafoid.skate.editor.imgui.data.UiConstants.TOOLBAR_HEIGHT
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.navigation.NavigationOverlay
import com.pafoid.skate.editor.settings.GameUiView
import com.pafoid.skate.editor.settings.MemoryViewportAspectStore
import com.pafoid.skate.editor.settings.ViewportAspectStore
import com.pafoid.skate.editor.systems.GizmoSystem
import com.pafoid.skate.editor.systems.PlayMode
import com.pafoid.skate.editor.systems.PlayModeController
import com.pafoid.skate.editor.ui.actions.EditorActions
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.getComponent
import imgui.ImGui
import imgui.ImVec2
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiWindowFlags

// One method per toolbar concern (slots, labels, buttons); splitting them would only move them.
@Suppress("TooManyFunctions")
class ViewportToolbar(
    private val engine: Engine,
    private val stringManager: StringManager,
    private val gizmoSystem: GizmoSystem,
    private val playMode: PlayModeController,
    private val helpButton: (Float) -> Unit = {},
    private val state: ViewportToolbarState = ViewportToolbarState(),
) {
    private val aspectCombo = AspectPreviewCombo(stringManager)
    private val logger = engine.logger
    private var mode = PlayMode.EDIT

    /** Whether the toolbar is wide enough to put a label beside each icon; icons only below that. */
    private var labeled = false

    /** Whether each on/off button (a tool, a debug view) is on, for UI scripts. */
    private val toggles: Map<ToolbarButton, (Scene?) -> Boolean> = mapOf(
        ToolbarButton.SELECT to { _ -> gizmoSystem.usingGizmo == GizmoTool.SELECTION_GIZMO },
        ToolbarButton.TRANSLATE to { _ -> gizmoSystem.usingGizmo == GizmoTool.TRANSLATE_GIZMO },
        ToolbarButton.ROTATE to { _ -> gizmoSystem.usingGizmo == GizmoTool.ROTATION_GIZMO },
        ToolbarButton.SCALE to { _ -> gizmoSystem.usingGizmo == GizmoTool.SCALE_GIZMO },
        ToolbarButton.MEASURE to { _ -> gizmoSystem.usingGizmo == GizmoTool.MEASURE_GIZMO },
        ToolbarButton.SNAP to { _ -> gizmoSystem.snapEnabled },
        ToolbarButton.PHYSICS_DEBUG to { scene -> scene?.getComponent<ScenePhysicsComponent>()?.debugEnabled ?: false },
        ToolbarButton.IK_DEBUG to { _ -> engine.systemManager.getSystem<AnimationSystem>()?.drawIkDebug ?: false },
        ToolbarButton.NAVIGATION_DEBUG to { _ -> NavigationOverlay.enabled },
        ToolbarButton.RECORD_INPUT to { _ -> state.isRecordingInput() },
        ToolbarButton.EXPORT_REPLAY to { _ -> EditorViews.replay.isExporting },
        ToolbarButton.FULL_SCREEN to { _ -> state.isFullScreen() },
    )

    fun render(windowPos: ImVec2) {
        mode = playMode.mode
        val canReset = playMode.canReset
        val scene = engine.sceneManager.currentScene
        val toolbarPosY = windowPos.y + TOOLBAR_BUTTON_SPACING / 2f + ImGui.getStyle().framePaddingY

        labeled = true
        val labeledWidth = totalWidth()
        labeled = labeledWidth + LABELS_MARGIN <= ImGui.getWindowWidth()
        val groups = ViewportToolbarLayout.GROUPS.map { group ->
            group.map { button -> { renderSlot(button, ViewportToolbarLayout.isEnabled(button, mode, canReset), mode, scene) } }
        }
        renderButtonGroups(toolbarPosY, totalWidth(), groups)
    }

    private fun totalWidth(): Float = ViewportToolbarLayout.totalWidth(
        ViewportToolbarLayout.GROUPS, TOOLBAR_BUTTON_SPACING, SEPARATOR_SPACING * 2 + SEPARATOR_WIDTH, ::slotWidth,
    )

    private fun iconOf(button: ToolbarButton): String =
        if (button == ToolbarButton.GAME_UI) state.gameUiView().icon else ViewportToolbarLayout.icon(button, mode)

    private fun labeledText(button: ToolbarButton): String? =
        ViewportToolbarLayout.labelKey(button, mode)?.takeIf { labeled }?.let {
            iconOf(button) + " " + stringManager.getString(it)
        }

    private fun iconButton(button: ToolbarButton): Boolean {
        val text = labeledText(button)
            ?: return ImGui.button(iconOf(button) + "##" + button.name, TOOLBAR_BUTTON_HEIGHT, TOOLBAR_BUTTON_HEIGHT)
        return ImGui.button(text + "##" + button.name, slotWidth(button), TOOLBAR_BUTTON_HEIGHT)
    }

    private fun slotWidth(button: ToolbarButton): Float = labeledText(button)?.let {
        maxOf(TOOLBAR_BUTTON_HEIGHT, ImGui.calcTextSize(it).x + ImGui.getStyle().framePaddingX * 2f)
    } ?: when (button) {
        ToolbarButton.GIZMO_SPACE -> textButtonWidth(spaceLabelKey())
        ToolbarButton.SNAP -> textButtonWidth("lbl.viewport_toolbar.snap")
        ToolbarButton.ASPECT -> aspectCombo.width(state.aspect, state.projectAspect())
        else -> TOOLBAR_BUTTON_HEIGHT
    }

    private fun textButtonWidth(key: String): Float =
        ImGui.calcTextSize(stringManager.getString(key)).x + ImGui.getStyle().framePaddingX * 2f

    private fun spaceLabelKey(): String =
        if (gizmoSystem.localSpace) "lbl.viewport_toolbar.space_local" else "lbl.viewport_toolbar.space_world"

    private fun renderSlot(button: ToolbarButton, enabled: Boolean, mode: PlayMode, scene: Scene?) {
        ImGui.beginDisabled(!enabled)
        renderButton(button, mode, scene)
        // Scripts press it as `window.game_viewport/toolbar.play_pause`; the value says what it shows (`play`,
        // `pause`, `on`), for `expect`.
        if (UiProbe.active && button != ToolbarButton.ASPECT) {
            val on = toggles[button]?.invoke(scene)
            val value = when (button) {
                ToolbarButton.GAME_UI -> state.gameUiView().probeValue
                else -> ViewportToolbarLayout.probeValue(button, mode, gizmoSystem.localSpace, on)
            }
            UiProbe.item(ViewportToolbarLayout.probeKey(button), value = value)
        }
        ImGui.endDisabled()
    }

    private fun renderButton(button: ToolbarButton, mode: PlayMode, scene: Scene?) {
        when (button) {
            ToolbarButton.SELECT -> gizmoButton(
                ToolbarButton.SELECT, GizmoTool.SELECTION_GIZMO,
                "tooltip.viewport_toolbar.select_tool", EditorShortcuts.GIZMO_SELECT,
            )
            ToolbarButton.TRANSLATE -> gizmoButton(
                ToolbarButton.TRANSLATE, GizmoTool.TRANSLATE_GIZMO,
                "tooltip.viewport_toolbar.translate_tool", EditorShortcuts.GIZMO_TRANSLATE,
            )
            ToolbarButton.ROTATE -> gizmoButton(
                ToolbarButton.ROTATE, GizmoTool.ROTATION_GIZMO,
                "tooltip.viewport_toolbar.rotate_tool", EditorShortcuts.GIZMO_ROTATE,
            )
            ToolbarButton.SCALE -> gizmoButton(
                ToolbarButton.SCALE, GizmoTool.SCALE_GIZMO,
                "tooltip.viewport_toolbar.scale_tool", EditorShortcuts.GIZMO_SCALE,
            )
            ToolbarButton.GIZMO_SPACE -> {
                if (stringManager.tippedWith(ImGui.button(stringManager.getString(spaceLabelKey()) + "##gizmoSpace"), "tooltip.viewport_toolbar.gizmo_space")) {
                    gizmoSystem.toggleSpace()
                }
            }
            ToolbarButton.SNAP -> {
                val on = gizmoSystem.snapEnabled
                if (on) pushLit()
                val steps = gizmoSystem.snapSteps
                val clicked = ImGui.button(stringManager.getString("lbl.viewport_toolbar.snap") + "##gizmoSnap")
                Tooltips.text(
                    stringManager.getString(
                        "tooltip.viewport_toolbar.snap",
                        stepText(steps.translate), stepText(steps.rotateDegrees), stepText(steps.scale),
                    ),
                )
                UiProbe.item("tooltip.viewport_toolbar.snap")
                if (clicked) gizmoSystem.toggleSnap()
                if (on) ImGui.popStyleColor(LIT_COLORS)
            }
            ToolbarButton.MEASURE -> {
                gizmoButton(
                    ToolbarButton.MEASURE, GizmoTool.MEASURE_GIZMO,
                    "tooltip.viewport_toolbar.measure_tool", EditorShortcuts.MEASURE,
                )
                if (gizmoSystem.usingGizmo == GizmoTool.MEASURE_GIZMO && mode == PlayMode.EDIT) renderMeasurement()
            }
            ToolbarButton.PLAY_PAUSE -> renderPlayPause(mode)
            ToolbarButton.STOP -> {
                val active = mode != PlayMode.EDIT
                if (active) {
                    ImGui.pushStyleColor(ImGuiCol.Button, 0.6f, 0.1f, 0.1f, 1f)
                    ImGui.pushStyleColor(ImGuiCol.ButtonHovered, 0.8f, 0.2f, 0.2f, 1f)
                }
                if (stringManager.tippedWith(iconButton(ToolbarButton.STOP), "tooltip.viewport_toolbar.stop_simulation", EditorShortcuts.PLAY_TOGGLE)) {
                    EditorActions.runIfEnabled("play.stop")
                    logger.logEditor("Simulation stopped")
                }
                if (active) ImGui.popStyleColor(2)
            }
            // A prefab stage cannot play, so it cannot record either.
            ToolbarButton.RECORD_INPUT -> RecordInputButton.render(
                stringManager, state.isRecordingInput(),
                canStart = scene?.prefabSource == null, size = TOOLBAR_BUTTON_HEIGHT,
            )
            ToolbarButton.REPLAY -> ReplayButtons.renderOpen(stringManager, TOOLBAR_BUTTON_HEIGHT)
            ToolbarButton.EXPORT_REPLAY -> ReplayButtons.renderExport(stringManager, TOOLBAR_BUTTON_HEIGHT)
            ToolbarButton.RESET -> {
                if (stringManager.tippedWith(iconButton(ToolbarButton.RESET), "tooltip.viewport_toolbar.reset_scene")) {
                    EditorActions.runIfEnabled("play.reset")
                    logger.logEditor("Scene reset")
                }
            }
            ToolbarButton.PHYSICS_DEBUG -> {
                val on = scene?.getComponent<ScenePhysicsComponent>()?.debugEnabled ?: false
                if (on) ImGui.pushStyleColor(ImGuiCol.Button, 0.2f, 0.6f, 0.2f, 1f)
                if (stringManager.tippedWith(iconButton(ToolbarButton.PHYSICS_DEBUG), "tooltip.viewport_toolbar.physics_debug")) {
                    EditorActions.runIfEnabled("debug.physics")
                    logger.logEditor("Physics debug toggled")
                }
                if (on) ImGui.popStyleColor()
            }
            ToolbarButton.IK_DEBUG -> {
                val on = engine.systemManager.getSystem<AnimationSystem>()?.drawIkDebug ?: false
                if (on) ImGui.pushStyleColor(ImGuiCol.Button, 0.2f, 0.6f, 0.2f, 1f)
                if (stringManager.tippedWith(iconButton(ToolbarButton.IK_DEBUG), "tooltip.viewport_toolbar.ik_debug")) {
                    EditorActions.runIfEnabled("debug.ik")
                }
                if (on) ImGui.popStyleColor()
            }
            ToolbarButton.NAVIGATION_DEBUG -> {
                // An editor view toggle, like the terrain's deformation overlay; nothing in the project changes.
                val on = NavigationOverlay.enabled
                if (on) ImGui.pushStyleColor(ImGuiCol.Button, 0.2f, 0.6f, 0.2f, 1f)
                if (stringManager.tippedWith(iconButton(ToolbarButton.NAVIGATION_DEBUG), "tooltip.viewport_toolbar.navigation_debug")) {
                    NavigationOverlay.enabled = !on
                }
                if (on) ImGui.popStyleColor()
            }
            ToolbarButton.GAME_UI -> {
                val view = state.gameUiView()
                val on = view != GameUiView.ALL
                if (on) ImGui.pushStyleColor(ImGuiCol.Button, 0.2f, 0.6f, 0.2f, 1f)
                if (stringManager.tippedWith(iconButton(ToolbarButton.GAME_UI), view.tooltipKey)) {
                    state.setGameUiView(view.next)
                }
                if (on) ImGui.popStyleColor()
            }
            ToolbarButton.ASPECT -> aspectCombo.render(state.aspect, state.projectAspect())
            // A square like the other toolbar buttons, so it fills its slot of the toolbar width.
            ToolbarButton.HELP -> helpButton(TOOLBAR_BUTTON_HEIGHT)
            ToolbarButton.SCREENSHOT -> {
                if (stringManager.tippedWith(iconButton(ToolbarButton.SCREENSHOT), "tooltip.viewport_toolbar.screenshot")) {
                    EditorActions.runIfEnabled("viewport.screenshot")
                    logger.logEditor("Screenshot requested")
                }
            }
            ToolbarButton.FULL_SCREEN ->
                FullScreenButton.render(stringManager, state.isFullScreen(), TOOLBAR_BUTTON_HEIGHT)
        }
    }

    private fun stepText(value: Float): String = value.toString().removeSuffix(".0")

    private fun gizmoButton(button: ToolbarButton, gizmoId: Int, tooltipKey: String, shortcut: EditorShortcut) {
        val isActive = gizmoSystem.usingGizmo == gizmoId
        if (isActive) pushLit()
        if (stringManager.tippedWith(iconButton(button), tooltipKey, shortcut)) {
            EditorViews.viewport.toggleGizmo(gizmoId)
        }
        if (isActive) ImGui.popStyleColor(LIT_COLORS)
    }

    private fun renderMeasurement() {
        val tool = gizmoSystem.measureGizmo
        val text = tool.measurementText ?: return
        val pos = tool.measurementPos ?: return
        ImGui.setNextWindowPos(pos.x, pos.y)
        ImGui.beginTooltip()
        ImGui.text(text)
        ImGui.endTooltip()
    }

    private fun renderPlayPause(mode: PlayMode) {
        if (ViewportToolbarLayout.showsPause(mode)) {
            ImGui.pushStyleColor(ImGuiCol.Button, 0.6f, 0.4f, 0.1f, 1f)
            if (stringManager.tippedWith(iconButton(ToolbarButton.PLAY_PAUSE), "tooltip.viewport_toolbar.pause_simulation", EditorShortcuts.PLAY_TOGGLE)) {
                EditorActions.runIfEnabled("play.pause")
                logger.logEditor("Simulation paused")
            }
            ImGui.popStyleColor()
            return
        }
        // A prefab stage cannot play: the button is greyed and says why.
        if (engine.sceneManager.currentScene?.prefabSource != null) {
            ImGui.beginDisabled()
            iconButton(ToolbarButton.PLAY_PAUSE)
            ImGui.endDisabled()
            Tooltips.show(stringManager, "inspector.prefab.stage.play_disabled")
            return
        }
        val tooltipKey = if (mode == PlayMode.PAUSED) "tooltip.viewport_toolbar.resume_simulation" else "tooltip.viewport_toolbar.play_simulation"
        if (stringManager.tippedWith(iconButton(ToolbarButton.PLAY_PAUSE), tooltipKey, EditorShortcuts.PLAY_TOGGLE)) {
            EditorActions.runIfEnabled("play.play")
            logger.logEditor("Simulation started")
        }
    }

    private fun renderButtonGroups(toolbarPosY: Float, totalButtonWidth: Float, groups: List<List<() -> Unit>>) {
        val toolbarPosX = TOOLBAR_BUTTON_SPACING / 2f + ImGui.getStyle().framePaddingX

        // The child starts a little above the buttons: they were drawn exactly on its clip top, which cut their top
        // edge, the `?` included.
        val margin = HelpButtonLayout.MIN_CLIP_CLEARANCE
        ImGui.setCursorPos(toolbarPosX, toolbarPosY - margin)
        ImGui.beginChild(
            "GameViewportToolbar",
            totalButtonWidth,
            TOOLBAR_HEIGHT + margin,
            false,
            ImGuiWindowFlags.NoBackground or ImGuiWindowFlags.NoDecoration
        )
        ImGui.setCursorPosY(margin)

        groups.forEachIndexed { groupIndex, buttons ->
            if (groupIndex > 0) {
                ImGui.sameLine(0f, SEPARATOR_SPACING)
            }

            buttons.forEachIndexed { buttonIndex, button ->
                button()
                if (buttonIndex < buttons.size - 1) {
                    ImGui.sameLine(0f, TOOLBAR_BUTTON_SPACING)
                }
            }
        }

        ImGui.endChild()
    }
}

/** What the toolbar shows from outside the viewport: full screen and a running Play input take. */
class ViewportToolbarState(
    val isFullScreen: () -> Boolean = { false },
    val isRecordingInput: () -> Boolean = { false },
    val gameUiView: () -> GameUiView = { GameUiView.ALL },
    val setGameUiView: (GameUiView) -> Unit = {},
    val aspect: ViewportAspectStore = MemoryViewportAspectStore(),
    /** The project's FIXED aspect, or 0. */
    val projectAspect: () -> Float = { 0f },
)

private const val LIT_COLORS = 3

// Room kept free of the toolbar at the viewport's right edge (the overlays and the corner).
private const val LABELS_MARGIN = 160f

private fun pushLit() {
    ImGui.pushStyleColor(ImGuiCol.Button, 0.2f, 0.6f, 0.2f, 1f)
    ImGui.pushStyleColor(ImGuiCol.ButtonHovered, 0.3f, 0.75f, 0.3f, 1f)
    ImGui.pushStyleColor(ImGuiCol.ButtonActive, 0.35f, 0.85f, 0.35f, 1f)
}
