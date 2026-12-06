package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.animation.controllereditor.AnimatorLayout
import com.pafoid.skate.editor.animation.controllereditor.AnimatorWindowController
import com.pafoid.skate.editor.animation.controllereditor.conditionOperatorsFor
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.TrailingButtons
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.animation.graph.ConditionOp
import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.animation.graph.TransitionCondition
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.Animator
import imgui.ImGui

/** The transition inspector of the Animator window, and the outgoing-transitions list of the state inspectors. */
class AnimatorTransitionInspector(
    private val controller: AnimatorWindowController,
    private val strings: StringManager,
    private val ui: AnimatorUi,
) {

    /** Transitions leaving [node] in the order they are checked, with priority arrows. */
    fun outgoing(node: String) {
        val asset = controller.asset ?: return
        ui.section(strings.getString("lbl.animator_window.transitions_out"))
        val list = controller.transitions.from(node)
        if (list.isEmpty()) MImGui.textDisabled(strings.getString("lbl.animator_window.no_transitions"))
        list.forEachIndexed { pos, index ->
            ImGui.pushID("out:$index")
            ImGui.beginDisabled(pos == 0)
            if (strings.tippedWith(ui.iconButton(Icons.ARROW_UP), "btn.animator_window.priority_up.tooltip")) controller.transitions.move(index, -1)
            ImGui.endDisabled()
            ui.flow(ui.iconButtonWidth())
            ImGui.beginDisabled(pos == list.lastIndex)
            if (strings.tippedWith(ui.iconButton(Icons.ARROW_DOWN), "btn.animator_window.priority_down.tooltip")) controller.transitions.move(index, 1)
            ImGui.endDisabled()
            ui.flow(ui.em(AnimatorLayout.MIN_TEXT_EMS))
            if (ui.wrappedSelectable("###sel", ui.sentence(asset.transitions[index]), false)) controller.selectTransition(index)
            ImGui.popID()
        }
    }

    fun render(index: Int) {
        val asset = controller.asset ?: return
        val t = asset.transitions.getOrNull(index) ?: return
        ImGui.pushID("transition:$index")
        val from = t.from ?: strings.getString("lbl.animator_window.any_state")
        ui.section(strings.getString("lbl.animator_window.transition", from, t.to))
        val siblings = asset.transitions.indices.filter { asset.transitions[it].from == t.from && asset.transitions[it].to == t.to }
        if (siblings.size > 1) {
            siblings.forEachIndexed { n, i ->
                val label = "${n + 1}"
                if (n > 0) ui.flow(ImGui.getFrameHeight() + ImGui.getStyle().itemInnerSpacingX + ImGui.calcTextSize(label).x)
                if (ImGui.radioButton("$label###sib:$i", i == index)) controller.selectTransition(i)
            }
            Tooltips.always(strings.getString("lbl.animator_window.siblings.tooltip"))
        }

        ui.section(strings.getString("lbl.animator_window.conditions"))
        val params = controller.parameters()
        t.conditions.forEachIndexed { ci, c -> conditionRow(index, ci, c, params) }
        if (t.conditions.isEmpty()) MImGui.textDisabled(strings.getString("lbl.animator_window.no_conditions"))
        if (strings.tipped(ui.iconLabelButton("${Icons.PLUS} ${strings.getString("btn.animator_window.add_condition")}"), "btn.animator_window.add_condition")) controller.transitions.addCondition(index)

        ui.section(strings.getString("lbl.animator_window.timing"))
        if (ui.labeledCheckbox("lbl.animator_window.exit_time", t.hasExitTime)) controller.transitions.update(index) { it.copy(hasExitTime = !it.hasExitTime) }
        if (t.hasExitTime) {
            ui.floatCommit("exit:$index", ui.labeled("lbl.animator_window.exit_at"), t.exitTime * 100f, 0.5f, 0f, 500f, "%.0f %%")
                ?.let { v -> controller.transitions.update(index) { it.copy(exitTime = v / 100f) } }
            Tooltips.always(strings.getString("lbl.animator_window.exit_at.tooltip"))
        }
        ui.floatCommit("blend:$index", ui.labeled("lbl.animator_window.blend"), t.duration, 0.01f, 0f, 10f, "%.2f s")
            ?.let { v -> controller.transitions.update(index) { it.copy(duration = v) } }
        Tooltips.always(strings.getString("lbl.animator_window.blend.tooltip"))
        if (t.conditions.isEmpty() && !t.hasExitTime) ui.wrapped { MImGui.warningText(strings.getString("lbl.animator_window.never_fires")) }

        if (t.from == null) {
            ui.section(strings.getString("lbl.animator_window.except_from"))
            for (s in asset.states) {
                if (ui.dataCheckbox("except:${s.name}", s.name, s.name in t.exceptFrom, "lbl.animator_window.except_from.tooltip")) {
                    controller.transitions.update(index) { it.copy(exceptFrom = if (s.name in it.exceptFrom) it.exceptFrom - s.name else it.exceptFrom + s.name) }
                }
            }
        }

        ImGui.spacing()
        ui.buttonRow("btn.animator_window.delete_transition" to { controller.transitions.remove(index) })
        ImGui.popID()
    }

    /** One condition: the parameter and Remove on the first line, then the test and the value (ANI-25: they wrap). */
    private fun conditionRow(index: Int, ci: Int, c: TransitionCondition, params: List<ParameterDef>) {
        ImGui.pushID("cond:$ci")
        if (ci > 0) ImGui.separator()
        val type = params.firstOrNull { it.name == c.parameter }?.type
        val row = ui.trailing(listOf(ui.iconButtonWidth()))
        if (ImGui.beginCombo("##param", c.parameter)) {
            for (p in params) if (ImGui.selectable("${p.name}###p:${p.name}", p.name == c.parameter)) controller.transitions.setCondition(index, ci, c.copy(parameter = p.name))
            ImGui.endCombo()
        }
        Tooltips.always(strings.getString("lbl.animator_window.condition_parameter.tooltip"))
        row.next()
        if (strings.tippedWith(ui.iconButton(Icons.TRASH), "btn.animator_window.remove_condition.tooltip")) controller.transitions.removeCondition(index, ci)
        val numeric = c.op == ConditionOp.GREATER || c.op == ConditionOp.LESS || c.op == ConditionOp.EQUALS
        val avail = ImGui.getContentRegionAvailX()
        val valueWidth = ui.em(AnimatorLayout.MIN_VALUE_EMS)
        val opWidth = if (numeric && avail - valueWidth - ImGui.getStyle().itemSpacingX >= ui.em(TrailingButtons.MIN_FIELD_EMS)) {
            avail - valueWidth - ImGui.getStyle().itemSpacingX
        } else avail
        ImGui.setNextItemWidth(opWidth)
        if (ImGui.beginCombo("##op", ui.opName(c.op))) {
            for (op in conditionOperatorsFor(type)) if (ImGui.selectable("${ui.opName(op)}###op:${op.name}", op == c.op)) controller.transitions.setCondition(index, ci, c.copy(op = op))
            ImGui.endCombo()
        }
        Tooltips.always(strings.getString("lbl.animator_window.condition_op.tooltip"))
        if (numeric) {
            ui.flow(valueWidth)
            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX().coerceAtMost(valueWidth).coerceAtLeast(1f))
            ui.floatCommit("threshold:$index:$ci", "##threshold", c.threshold, 0.05f, -1e6f, 1e6f, "%.2f")
                ?.let { controller.transitions.setCondition(index, ci, c.copy(threshold = it)) }
            Tooltips.always(strings.getString("lbl.animator_window.threshold.tooltip"))
        }
        if (type != null && c.op !in conditionOperatorsFor(type)) ui.wrapped { MImGui.warningText(strings.getString("lbl.animator_window.op_mismatch")) }
        ImGui.popID()
    }
}
