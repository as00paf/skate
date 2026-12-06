package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.animation.controllereditor.AnimatorWindowController
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset.Companion.ANY_STATE_NODE
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.Animator
import imgui.ImGui

/** The Animator window's right panel: the inspector of the selection, else the controller's settings. */
class AnimatorInspector(
    engine: Engine,
    projectManager: ProjectManager,
    private val controller: AnimatorWindowController,
    private val strings: StringManager,
    private val ui: AnimatorUi,
) {
    private val transitions = AnimatorTransitionInspector(controller, strings, ui)
    private val states = AnimatorStateInspector(engine, projectManager, controller, strings, ui, transitions)

    fun render() {
        val doc = controller.document ?: return
        ImGui.beginDisabled(doc.readOnly)
        val transition = controller.selectedTransition
        val state = controller.selectedState
        when {
            transition != null -> transitions.render(transition)
            state != null -> states.render(state)
            controller.selectedNodes.singleOrNull() == ANY_STATE_NODE -> anyStateInspector()
            controller.selectedNodes.size > 1 -> ui.wrapped { MImGui.textDisabled(strings.getString("lbl.animator_window.multi", controller.selectedNodes.size)) }
            else -> controllerInspector()
        }
        ImGui.endDisabled()
    }

    private fun controllerInspector() {
        val asset = controller.asset ?: return
        ui.section(strings.getString("lbl.animator_window.controller_settings"))
        ui.textCommit("controller_name", ui.labeled("lbl.animator_window.controller_name"), asset.name)?.let { controller.setControllerName(it) }
        Tooltips.always(strings.getString("lbl.animator_window.controller_name.tooltip"))
        if (ImGui.beginCombo(ui.labeled("lbl.animator_window.default_state"), asset.defaultState)) {
            for (s in asset.states) if (ImGui.selectable("${s.name}###default:${s.name}", s.name == asset.defaultState)) controller.setDefault(s.name)
            ImGui.endCombo()
        }
        Tooltips.always(strings.getString("lbl.animator_window.default_state.tooltip"))
        problems()
        if (asset.clips.isNotEmpty()) {
            ui.section(strings.getString("lbl.animator_window.clip_files"))
            for (c in asset.clips) ui.textWrapped(c)
        }
        // Blend trees are edited in the state inspector (ANI-23); poses and clip fits stay read-only.
        if (asset.poses.isNotEmpty() || asset.clipFits.isNotEmpty()) {
            ui.section(strings.getString("lbl.animator_window.read_only_parts"))
            if (asset.poses.isNotEmpty()) ui.textWrapped(strings.getString("lbl.animator_window.poses", asset.poses.keys.joinToString()))
            if (asset.clipFits.isNotEmpty()) ui.textWrapped(strings.getString("lbl.animator_window.clip_fits", asset.clipFits.keys.joinToString()))
        }
        ImGui.spacing()
        ui.textWrapped(strings.getString("lbl.animator_window.how_to"))
    }

    private fun problems() {
        val errors = controller.errors()
        val warnings = controller.warnings()
        if (errors.isEmpty() && warnings.isEmpty()) {
            if (controller.preview != null) ui.wrapped { MImGui.successText(strings.getString("lbl.animator_window.no_problems")) }
            return
        }
        ui.section(strings.getString("lbl.animator_window.problems"))
        ui.wrapped {
            errors.forEach { MImGui.errorText(it) }
            warnings.forEach { MImGui.warningText(it) }
        }
    }

    private fun anyStateInspector() {
        ui.section(strings.getString("lbl.animator_window.any_state"))
        ui.textWrapped(strings.getString("lbl.animator_window.any_state_help"))
        transitions.outgoing(ANY_STATE_NODE)
        ui.buttonRow("btn.animator_window.make_transition" to { controller.transitions.startConnect(ANY_STATE_NODE) })
    }
}
