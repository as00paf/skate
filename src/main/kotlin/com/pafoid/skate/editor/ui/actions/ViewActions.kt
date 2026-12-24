package com.pafoid.skate.editor.ui.actions

import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.data.ToolWindowBinding
import com.pafoid.skate.editor.data.ViewportCameraGate
import com.pafoid.skate.editor.gizmos.GizmoTool
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.systems.PlayMode
import com.pafoid.skate.editor.vcs.VcsWindows
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem

internal object ViewActions {
    private val gizmos = mapOf(
        "select" to GizmoTool.SELECTION_GIZMO,
        "translate" to GizmoTool.TRANSLATE_GIZMO,
        "rotate" to GizmoTool.ROTATION_GIZMO,
        "scale" to GizmoTool.SCALE_GIZMO,
        "measure" to GizmoTool.MEASURE_GIZMO,
    )

    private val notTyping: (ActionContext) -> Boolean = { !it.textInputActive }

    val windows: List<EditorAction> = listOf(
        EditorAction(
            EditorActions.WINDOW_SHOW, "action.window.show", Icons.WINDOW_RESTORE,
            params = mapOf("name" to "window name, e.g. window.console"),
        ) { it.windows.show(it.string("name")) },
        EditorAction(
            EditorActions.WINDOW_HIDE, "action.window.hide", Icons.WINDOW_CLOSE,
            params = mapOf("name" to "window name, e.g. window.console"),
        ) { it.windows.hide(it.string("name")) },
        EditorAction("window.show_default", "action.window.show_default", Icons.WINDOW_RESTORE) {
            it.windows.showDefault()
        },
        EditorAction("window.hide_all", "action.window.hide_all", Icons.WINDOW_CLOSE) { it.windows.hideAll() },
        EditorAction("view.reset_layout", "menu.view.reset_layout", Icons.ARROW_ROTATE) { it.windows.resetLayout() },
        EditorAction(
            "view.fullscreen", "lbl.keybindings.fullscreen", Icons.EXPAND,
            shortcuts = listOf(EditorShortcuts.FULLSCREEN), inPlay = true,
        ) { it.windows.toggleFullScreen() },
        EditorAction(
            "window.maximize", "search.action.maximize_window", Icons.WINDOW_MAXIMIZE,
            keywords = listOf("maximize", "maximise", "full", "screen", "window", "panel", "zoom", "focus"),
            descriptionKey = "search.action.maximize_window.desc",
            shortcuts = listOf(EditorShortcuts.MAXIMIZE_WINDOW),
            enabled = { ViewportCameraGate.maximizeShortcutAllowed(it.viewportFocused, it.textInputActive) },
        ) { it.windows.toggleMaximizeFocused() },
        EditorAction(
            "window.restore", "search.action.restore_layout", Icons.WINDOW_RESTORE,
            keywords = listOf("restore", "layout", "window", "unmaximize", "panels"),
            descriptionKey = "search.action.restore_layout.desc",
        ) { it.windows.restoreMaximized() },
        EditorAction(
            "window.help", "lbl.keybindings.help", Icons.QUESTION_CIRCLE,
            shortcuts = listOf(EditorShortcuts.HELP), enabled = notTyping,
        ) { it.windows.helpForFocused() },
        EditorAction(
            "editor.search", "menu.edit.search", Icons.SEARCH, shortcuts = listOf(EditorShortcuts.SEARCH),
        ) { it.windows.show(SEARCH_WINDOW) },
    ) + EditorShortcuts.TOOL_WINDOWS.map { shortcut ->
        val window = (shortcut.binding as ToolWindowBinding).window
        EditorAction(
            "window.tool.${window.removePrefix("window.")}", window, Icons.WINDOW_RESTORE,
            shortcuts = listOf(shortcut), enabled = notTyping,
        ) { it.windows.toggleToolWindow(window) }
    }

    val play: List<EditorAction> = listOf(
        EditorAction(
            "play.toggle", "lbl.keybindings.play_toggle", Icons.PLAY,
            shortcuts = listOf(EditorShortcuts.PLAY_TOGGLE), inPlay = true, enabled = { it.sceneOrNull != null },
        ) { it.play.request(PlayRequest.TogglePlay) },
        EditorAction(
            "play.play_pause", "menu.play.play_pause", Icons.PLAY,
            checked = { it.play.mode == PlayMode.PLAYING },
        ) { it.play.request(if (it.play.mode == PlayMode.PLAYING) PlayRequest.Pause else PlayRequest.Play) },
        EditorAction(
            "play.play", "search.action.play", Icons.PLAY,
            keywords = listOf("play", "start", "run", "simulate", "simulation"),
            descriptionKey = "search.action.play.desc",
        ) { it.play.request(PlayRequest.Play) },
        EditorAction("play.pause", "action.play.pause", Icons.PAUSE, enabled = { it.play.mode == PlayMode.PLAYING }) {
            it.play.request(PlayRequest.Pause)
        },
        EditorAction(
            "play.stop", "search.action.stop", Icons.STOP,
            keywords = listOf("stop", "pause", "end", "halt", "simulation"), descriptionKey = "search.action.stop.desc",
            enabled = { it.play.mode != PlayMode.EDIT },
        ) { it.play.request(PlayRequest.Stop) },
        EditorAction("play.reset", "menu.play.reset", Icons.ARROW_ROTATE, enabled = { it.play.canReset }) {
            it.play.request(PlayRequest.Reset)
        },
        EditorAction("play.record_input", "action.play.record_input", Icons.CIRCLE) {
            it.play.request(PlayRequest.ToggleInputRecording)
        },
        EditorAction("play.replay", "action.play.replay", Icons.HISTORY, enabled = { it.replay.canOpen }) {
            it.replay.open()
        },
        EditorAction(
            "play.export_replay", "action.play.export_replay", Icons.FILM,
            enabled = { it.replay.isExporting || it.replay.canExport },
        ) { it.replay.toggleExport() },
    )

    val viewport: List<EditorAction> = listOf(
        EditorAction(
            "viewport.focus_selected", "lbl.keybindings.focus", Icons.CROSSHAIRS,
            shortcuts = listOf(EditorShortcuts.FOCUS), enabled = { it.selectedOrNull != null },
        ) { it.viewport.focusSelected() },
        EditorAction(
            "viewport.frame_all", "lbl.keybindings.frame_all", Icons.EXPAND,
            shortcuts = listOf(EditorShortcuts.FRAME_ALL),
            enabled = { it.sceneOrNull != null },
        ) { it.viewport.frameAll() },
        EditorAction("viewport.reset_camera", "lbl.keybindings.camera_reset", Icons.CAMERA) {
            it.viewport.resetCamera()
        },
        EditorAction(
            EditorActions.GIZMO, "action.viewport.gizmo", Icons.MOVE,
            params = mapOf("tool" to gizmos.keys.joinToString("|")),
        ) {
            val tool = it.string("tool")
            val gizmo = gizmos[tool] ?: throw ActionFailure("No tool '$tool' (${gizmos.keys.joinToString()})")
            it.viewport.toggleGizmo(gizmo)
        },
        EditorAction("viewport.screenshot", "tooltip.viewport_toolbar.screenshot", Icons.CAMERA) {
            it.viewport.screenshot()
        },
        EditorAction("debug.physics", "tooltip.viewport_toolbar.physics_debug", Icons.ATOM) {
            it.engine.systemManager.getSystem<PhysicsSystem>()?.toggleDebug()
        },
        EditorAction("debug.ik", "action.debug.ik", Icons.LINK) { ctx ->
            ctx.engine.systemManager.getSystem<AnimationSystem>()?.let { it.drawIkDebug = !it.drawIkDebug }
        },
        EditorAction("console.clear", "context.console.clear_all_logs", Icons.TRASH) { it.engine.logger.clearLogs() },
        EditorAction("render.enable_all_passes", "lbl.render_graph.enable_all", Icons.CHECK) {
            RenderPassToggles.enableAll(it.engine.renderer.renderGraph)
        },
    )

    val vcs: List<EditorAction> = listOf(
        EditorAction(
            "vcs.commit", "search.action.vcs_commit", Icons.CHECK,
            keywords = listOf("git", "commit", "changes", "vcs", "version", "diff"),
            descriptionKey = "search.action.vcs_commit.desc", shortcuts = listOf(EditorShortcuts.VCS_COMMIT),
        ) { it.windows.show(VcsWindows.COMMIT) },
        EditorAction(
            "vcs.history", "search.action.vcs_history", Icons.HISTORY,
            keywords = listOf("git", "log", "history", "commits", "branches", "vcs", "version"),
            descriptionKey = "search.action.vcs_history.desc",
        ) { it.windows.show(VcsWindows.LOG) },
        EditorAction(
            EditorActions.VCS_FETCH, "vcs.fetch", Icons.ARROW_DOWN,
            keywords = listOf("git", "fetch", "remote", "origin", "download", "vcs"),
            descriptionKey = "search.action.vcs_fetch.desc", enabled = { it.vcs.available },
        ) { it.vcs.fetch() },
    )

    const val SEARCH_WINDOW = "window.search"
}
