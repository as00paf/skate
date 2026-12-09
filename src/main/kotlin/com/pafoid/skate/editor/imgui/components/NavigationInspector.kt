package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.navigation.LevelHashes
import com.pafoid.skate.editor.navigation.NavBakeState
import com.pafoid.skate.editor.navigation.NavBakeStatus
import com.pafoid.skate.editor.navigation.NavBakes
import com.pafoid.skate.editor.navigation.NavigationOverlay
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import imgui.ImGui

private const val NAV = "component.NavigationComponent"

/** Fields of [NavigationComponent] the Bake section shows instead of the generic rows. */
internal val NAVIGATION_SKIP = setOf("bakedCells", "bakeMillis")

/**
 * Navigation inspector (EDT-167, GPL-74 §5): the generic rows (bake box, agent, walkable layers, the saved `.nav`),
 * then the Bake section:
 * - the state, baked / stale / not baked, with its walkable cells and spans;
 * - **Bake**, run off the UI thread with a progress bar and **Cancel** ([NavBakes]); the grid is saved beside the
 *   scene and the component points at it (one undo step);
 * - **Clear**, which forgets the saved grid (undoable; the `.nav` file stays).
 */
fun NavigationComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    reflectedImgui(engine, skip = NAVIGATION_SKIP)

    sectionHeader(strings.getString("$NAV.bake"))
    Tooltips.showIfPresent(strings, "$NAV.bake${Tooltips.SUFFIX}")
    val owner = gameObject
    val scene = engine.sceneManager.currentScene
    val bakes = NavBakes.shared
    val job = bakes?.job(this)
    val grid = NavigationOverlay.gridOf(this, engine.assetsManager.paths)
    val hash = if (owner != null && scene != null && job == null) LevelHashes.shared.of(scene, owner, this) else null
    val state = NavBakeStatus.of(grid, hash)

    MImGui.row(strings.getString("$NAV.bake.state"), "nav.bake.state", labelExtra = { Tooltips.showIfPresent(strings, "$NAV.bake.state${Tooltips.SUFFIX}") }) {
        val text = strings.getString("$NAV.bake.state.${state.name}")
        ImGui.pushTextWrapPos(0f)
        if (state == NavBakeState.STALE) MImGui.warningText(text) else ImGui.textDisabled(text)
        ImGui.popTextWrapPos()
        Tooltips.showIfPresent(strings, "$NAV.bake.state.${state.name}${Tooltips.SUFFIX}")
    }
    if (grid != null) {
        inspectorRow(strings, "nav.bake.cells", "$NAV.bake.cells") {
            ImGui.pushTextWrapPos(0f)
            ImGui.textDisabled(strings.getString("$NAV.bake.cells.value", grid.walkableCount, grid.spanCount, grid.sizeX, grid.sizeZ))
            ImGui.popTextWrapPos()
        }
    }

    if (job != null) {
        val percent = (job.progress * 100f).toInt()
        ImGui.progressBar(job.progress, -1f, 0f, strings.getString("$NAV.bake.progress", percent))
        Tooltips.showIfPresent(strings, "$NAV.bake.progress${Tooltips.SUFFIX}")
        if (strings.tippedWith(MImGui.fitButton(strings.label("$NAV.bake.cancel", "${Icons.STOP} ")), "$NAV.bake.cancel.tooltip")) bakes.cancel(this)
    } else {
        bakeButtons(engine, bakes, scene)
    }
    bakes?.outcome(this)?.let { outcome(engine, it) }
}

private fun NavigationComponent.bakeButtons(engine: Engine, bakes: NavBakes?, scene: Scene?) {
    val strings = engine.stringManager
    val owner = gameObject
    val reason = when {
        bakes == null || owner == null || scene == null -> "$NAV.bake.unavailable"
        scene.isRunning -> "$NAV.bake.playing"
        !enabled -> "$NAV.bake.disabled"
        else -> null
    }
    ImGui.beginDisabled(reason != null)
    if (strings.tippedWith(MImGui.fitButton(strings.label("$NAV.bake.button", "${Icons.PLAY} ")), "$NAV.bake.button.tooltip") && reason == null) {
        if (bakes!!.start(scene!!, owner!!)) LevelHashes.shared.invalidate(this)
    }
    ImGui.endDisabled()
    val clearLabel = strings.label("$NAV.bake.clear", "${Icons.TRASH} ")
    MImGui.sameLineIfFits(MImGui.buttonWidth(clearLabel))
    val clearable = navData.isNotBlank() || grid != null
    ImGui.beginDisabled(!clearable || scene?.isRunning == true)
    if (strings.tippedWith(MImGui.fitButton(clearLabel), "$NAV.bake.clear.tooltip")) {
        // Written in place: the inspector tracker makes it one undoable edit (navData; the grid is runtime state).
        navData = ""
        grid = null
        bakedCells = 0
        bakeMillis = 0f
    }
    ImGui.endDisabled()
    reason?.let { wrappedHint(strings.getString(it)) }
}

private fun outcome(engine: Engine, outcome: NavBakes.Outcome) {
    val strings = engine.stringManager
    ImGui.pushTextWrapPos(0f)
    when (outcome) {
        is NavBakes.Outcome.Saved -> ImGui.textDisabled(strings.getString("$NAV.bake.saved", outcome.path, outcome.millis))
        is NavBakes.Outcome.Failed -> MImGui.warningText(strings.getString("$NAV.bake.failed", outcome.reason))
        NavBakes.Outcome.Cancelled -> ImGui.textDisabled(strings.getString("$NAV.bake.cancelled"))
    }
    ImGui.popTextWrapPos()
}
