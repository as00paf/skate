package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.animation.clipeditor.OpenAnimationClip
import com.pafoid.skate.editor.animation.controllereditor.AnimatorLayout
import com.pafoid.skate.editor.animation.controllereditor.AnimatorWindowController
import com.pafoid.skate.editor.animation.controllereditor.BlendKind
import com.pafoid.skate.editor.animation.controllereditor.BlendPlot
import com.pafoid.skate.editor.animation.controllereditor.ClipOption
import com.pafoid.skate.editor.animation.controllereditor.ClipSource
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.TrailingButtons
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.animation.graph.Blend1DDef
import com.pafoid.skate.engine.animation.graph.Blend2DDef
import com.pafoid.skate.engine.animation.graph.ClipRef
import com.pafoid.skate.engine.animation.graph.MotionDef
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.Animator
import imgui.ImGui
import imgui.flag.ImGuiCol
import java.io.File

/** The state inspector of the Animator window: clip, speed, events, IK weights and its blend tree (ANI-23). */
class AnimatorStateInspector(
    private val engine: Engine,
    private val projectManager: ProjectManager,
    private val controller: AnimatorWindowController,
    private val strings: StringManager,
    private val ui: AnimatorUi,
    private val transitions: AnimatorTransitionInspector,
) {

    fun render(state: StateDef) {
        val asset = controller.asset ?: return
        ImGui.pushID("state:${state.name}")
        ui.section(strings.getString("lbl.animator_window.state"))
        ui.textCommit("state_name:${state.name}", ui.labeled("lbl.animator_window.name"), state.name)?.let { controller.renameState(state.name, it) }
        Tooltips.always(strings.getString("lbl.animator_window.name.tooltip"))
        if (ui.labeledCheckbox("lbl.animator_window.is_default", state.name == asset.defaultState) && state.name != asset.defaultState) controller.setDefault(state.name)

        val options = controller.clipOptions()
        val clipLabel = when {
            state.motion.isEmpty() -> strings.getString("lbl.animator_window.no_clip_rest")
            state.motion in asset.motions -> strings.getString("lbl.animator_window.blend_tree", state.motion)
            else -> state.motion
        }
        val editPath = options.firstOrNull { it.name == state.motion }?.path
        val clipRow = if (editPath != null) ui.labeledWithButtons("lbl.animator_window.clip", listOf(ui.iconButtonWidth())) else null
        val clipCombo = if (clipRow != null) clipRow.second else ui.labeled("lbl.animator_window.clip")
        if (ImGui.beginCombo(clipCombo, clipLabel)) {
            if (ImGui.selectable("${strings.getString("lbl.animator_window.no_clip_rest")}###clip_none", state.motion.isEmpty())) controller.setClip(state.name, null)
            var group: ClipSource? = null
            for (o in options) {
                if (o.source != group) { group = o.source; MImGui.textDisabled(strings.getString("lbl.animator_window.clip_source.${o.source.name.lowercase()}")) }
                if (ImGui.selectable("${o.name}###clip:${o.source}:${o.name}", o.name == state.motion)) controller.setClip(state.name, o)
                o.path?.let { Tooltips.always(it) }
            }
            for (key in asset.motions.keys) {
                if (ImGui.selectable("${strings.getString("lbl.animator_window.blend_tree", key)}###clip_tree:$key", key == state.motion)) controller.setClip(state.name, ClipOption(key, ClipSource.CHARACTER))
            }
            ImGui.endCombo()
        }
        Tooltips.always(strings.getString("lbl.animator_window.clip.tooltip"))
        if (clipRow != null && editPath != null) {
            clipRow.first.next()
            if (strings.tippedWith(ui.iconButton(Icons.EDIT), "btn.animator_window.edit_clip.tooltip")) {
                val file = projectManager.getProjectDirectory()?.let { File(it, editPath) }?.takeIf { it.isFile } ?: File(editPath)
                engine.eventSystem.publish(OpenAnimationClip(file.absolutePath))
            }
        }
        if (state.motion.isEmpty()) ui.wrapped { MImGui.warningText(strings.getString("lbl.animator_window.no_clip_warning")) }
        val tree = controller.blendTrees.of(state)
        if (tree == null) {
            ui.buttonRow(
                "btn.animator_window.make_blend_1d" to { controller.blendTrees.create(state.name, BlendKind.ONE_D) },
                "btn.animator_window.make_blend_2d" to { controller.blendTrees.create(state.name, BlendKind.TWO_D) },
            )
        }

        ui.floatCommit("state_speed:${state.name}", ui.labeled("lbl.animator_window.speed"), state.speed, 0.01f, -10f, 10f, "%.2f")
            ?.let { v -> controller.updateState(state.name) { it.copy(speed = v) } }
        Tooltips.always(strings.getString("lbl.animator_window.speed.tooltip"))
        if (ui.labeledCheckbox("lbl.animator_window.loop", state.loop)) controller.updateState(state.name) { it.copy(loop = !it.loop) }

        if (tree != null) blendTreeInspector(state, state.motion, tree)

        ui.section(strings.getString("lbl.animator_window.events"))
        state.events.forEachIndexed { i, e ->
            ImGui.pushID(i)
            ImGui.setNextItemWidth(AnimatorLayout.share(ImGui.getContentRegionAvailX(), ui.em(AnimatorLayout.MIN_VALUE_EMS)))
            ui.floatCommit("event_time:${state.name}:$i", "##event_time", e.time * 100f, 0.5f, 0f, 100f, "%.0f %%")
                ?.let { controller.updateEvent(state.name, i, e.copy(time = it / 100f)) }
            Tooltips.always(strings.getString("lbl.animator_window.event_time.tooltip"))
            ui.flow(ui.em(TrailingButtons.MIN_FIELD_EMS) + ui.iconButtonWidth() + ImGui.getStyle().itemSpacingX)
            val row = ui.trailing(listOf(ui.iconButtonWidth()))
            ui.textCommit("event_name:${state.name}:$i", "##event_name", e.name)?.let { controller.updateEvent(state.name, i, e.copy(name = it)) }
            Tooltips.always(strings.getString("lbl.animator_window.event_name.tooltip"))
            row.next()
            if (strings.tippedWith(ui.iconButton(Icons.TRASH), "btn.animator_window.remove_event.tooltip")) controller.removeEvent(state.name, i)
            ImGui.popID()
        }
        if (strings.tipped(ui.iconLabelButton("${Icons.PLUS} ${strings.getString("btn.animator_window.add_event")}"), "btn.animator_window.add_event")) {
            controller.addEvent(state.name, 0.5f, strings.getString("lbl.animator_window.new_event"))
        }

        ikWeights(state)

        transitions.outgoing(state.name)

        ImGui.spacing()
        ui.buttonRow(
            "btn.animator_window.make_transition" to { controller.transitions.startConnect(state.name) },
            "btn.animator_window.duplicate" to { controller.duplicateSelection() },
            "btn.animator_window.delete" to { controller.deleteSelection() },
        )
        ImGui.popID()
    }

    /** Per-state IK weights (ANI-30): chain name, weight, and the live crossfaded weight in play mode. */
    private fun ikWeights(state: StateDef) {
        ui.section(strings.getString("lbl.animator_window.ik_weights"))
        if (state.ik.isEmpty()) ui.wrapped { MImGui.textDisabled(strings.getString("lbl.animator_window.ik_weights.hint")) }
        state.ik.entries.forEachIndexed { i, (chain, weight) ->
            ImGui.pushID("ik:$i")
            ImGui.setNextItemWidth(AnimatorLayout.share(ImGui.getContentRegionAvailX(), ui.em(AnimatorLayout.MIN_VALUE_EMS)))
            ui.floatCommit("ik_weight:${state.name}:$chain", "##ik_weight", weight, 0.01f, 0f, 1f, "%.2f")
                ?.let { controller.ikWeights.set(state.name, chain, it) }
            Tooltips.always(strings.getString("lbl.animator_window.ik_weight.tooltip"))
            ui.flow(ui.em(TrailingButtons.MIN_FIELD_EMS) + ui.iconButtonWidth() + ImGui.getStyle().itemSpacingX)
            val row = ui.trailing(listOf(ui.iconButtonWidth()))
            ui.textCommit("ik_chain:${state.name}:$i", "##ik_chain", chain)?.let { controller.ikWeights.rename(state.name, chain, it) }
            Tooltips.always(strings.getString("lbl.animator_window.ik_chain.tooltip"))
            row.next()
            if (strings.tippedWith(ui.iconButton(Icons.TRASH), "btn.animator_window.remove_ik_weight.tooltip")) controller.ikWeights.remove(state.name, chain)
            if (controller.ikWeights.isKnown(chain) == false) ui.wrapped { MImGui.warningText(strings.getString("lbl.animator_window.ik_unknown_chain", chain)) }
            controller.ikWeights.live(chain)?.let { MImGui.textDisabled(strings.getString("lbl.animator_window.ik_live", "%.2f".format(it))) }
            ImGui.popID()
        }
        val options = controller.ikWeights.options(state)
        if (options.size > 1) {
            if (ImGui.beginCombo(ui.labeled("lbl.animator_window.ik_add_chain"), strings.getString("lbl.animator_window.ik_pick_chain"))) {
                for (o in options) if (ImGui.selectable("$o###ik_add:$o", false)) controller.ikWeights.add(state.name, o)
                ImGui.endCombo()
            }
            Tooltips.always(strings.getString("btn.animator_window.add_ik_weight.tooltip"))
        } else if (strings.tipped(ui.iconLabelButton("${Icons.PLUS} ${strings.getString("btn.animator_window.add_ik_weight")}"), "btn.animator_window.add_ik_weight")) {
            controller.ikWeights.add(state.name)
        }
    }

    private fun blendTreeInspector(state: StateDef, key: String, def: MotionDef) {
        ImGui.pushID("blend:$key")
        ui.section(strings.getString(if (def is Blend2DDef) "lbl.animator_window.blend_2d" else "lbl.animator_window.blend_1d"))
        ui.textCommit("blend_name:$key", ui.labeled("lbl.animator_window.blend_name"), key)?.let { controller.blendTrees.rename(key, it) }
        Tooltips.always(strings.getString("lbl.animator_window.blend_name.tooltip"))
        when (def) {
            is Blend1DDef -> parameterCombo("lbl.animator_window.blend_parameter", def.parameter) { controller.blendTrees.setParameter(key, 0, it) }
            is Blend2DDef -> {
                parameterCombo("lbl.animator_window.blend_parameter_x", def.parameterX) { controller.blendTrees.setParameter(key, 0, it) }
                parameterCombo("lbl.animator_window.blend_parameter_y", def.parameterY) { controller.blendTrees.setParameter(key, 1, it) }
            }
            is ClipRef -> Unit
        }
        blendPreview(key, def)

        ui.section(strings.getString("lbl.animator_window.blend_motions"))
        val weights = controller.blendTrees.previewWeights(key)
        val options = controller.clipOptions()
        val children: List<MotionDef> = when (def) {
            is Blend1DDef -> def.children.map { it.motion }
            is Blend2DDef -> def.children.map { it.motion }
            is ClipRef -> emptyList()
        }
        children.forEachIndexed { i, motion ->
            ImGui.pushID(i)
            ImGui.textUnformatted("${i + 1}.")
            ImGui.sameLine()
            val row = ui.trailing(listOf(ui.iconButtonWidth()))
            val current = (motion as? ClipRef)?.clip ?: strings.getString("lbl.animator_window.blend_nested")
            if (ImGui.beginCombo("##blend_clip", current)) {
                for (o in options) if (ImGui.selectable("${o.name}###blend_clip:${o.source}:${o.name}", o.name == current)) controller.blendTrees.setMotionClip(key, i, o)
                ImGui.endCombo()
            }
            Tooltips.always(strings.getString("lbl.animator_window.blend_clip.tooltip"))
            row.next()
            ImGui.beginDisabled(children.size <= 1)
            if (strings.tippedWith(ui.iconButton(Icons.TRASH), "btn.animator_window.remove_blend_motion.tooltip")) controller.blendTrees.removeMotion(key, i)
            ImGui.endDisabled()
            val share = AnimatorLayout.share(ImGui.getContentRegionAvailX(), ui.em(AnimatorLayout.MIN_VALUE_EMS))
            when (def) {
                is Blend1DDef -> {
                    ImGui.setNextItemWidth(share)
                    ui.floatCommit("blend_t:$key:$i", "##threshold", def.children[i].threshold, 0.01f, -1000f, 1000f, "%.2f")
                        ?.let { controller.blendTrees.setThreshold(key, i, it) }
                    Tooltips.always(strings.getString("lbl.animator_window.blend_threshold.tooltip", def.parameter))
                }
                is Blend2DDef -> {
                    val c = def.children[i]
                    ImGui.setNextItemWidth(share)
                    ui.floatCommit("blend_x:$key:$i", "##x", c.x, 0.01f, -1000f, 1000f, "%.2f")?.let { controller.blendTrees.setPosition(key, i, it, c.y) }
                    Tooltips.always(strings.getString("lbl.animator_window.blend_position.tooltip", def.parameterX))
                    ui.flow(share)
                    ImGui.setNextItemWidth(share)
                    ui.floatCommit("blend_y:$key:$i", "##y", c.y, 0.01f, -1000f, 1000f, "%.2f")?.let { controller.blendTrees.setPosition(key, i, c.x, it) }
                    Tooltips.always(strings.getString("lbl.animator_window.blend_position.tooltip", def.parameterY))
                }
                is ClipRef -> Unit
            }
            weights?.getOrNull(i)?.let { w ->
                val text = strings.getString("lbl.animator_window.blend_weight", Math.round(w * 100f))
                ui.flow(ImGui.calcTextSize(text).x)
                if (w > 0f) MImGui.successText(text) else MImGui.textDisabled(text)
                Tooltips.always(strings.getString("lbl.animator_window.blend_weight.tooltip"))
            }
            ImGui.popID()
        }
        if (strings.tipped(ui.iconLabelButton("${Icons.PLUS} ${strings.getString("btn.animator_window.add_blend_motion")}"), "btn.animator_window.add_blend_motion")) {
            ImGui.openPopup("##add_blend_motion")
        }
        if (ImGui.beginPopup("##add_blend_motion")) {
            if (options.isEmpty()) MImGui.textDisabled(strings.getString("lbl.animator_window.blend_no_clips"))
            for (o in options) if (ImGui.selectable("${o.name}###add_blend:${o.source}:${o.name}")) controller.blendTrees.addMotion(key, o)
            ImGui.endPopup()
        }
        ImGui.spacing()
        ui.buttonRow("btn.animator_window.blend_to_clip" to { controller.blendTrees.remove(state.name) })
        ImGui.popID()
    }

    /** A combo of the float parameters (the blend tree follows one per axis). */
    private fun parameterCombo(key: String, current: String, pick: (String) -> Unit) {
        if (ImGui.beginCombo(ui.labeled(key), current)) {
            val floats = controller.blendTrees.floatParameters()
            if (floats.isEmpty()) MImGui.textDisabled(strings.getString("lbl.animator_window.blend_no_floats"))
            for (p in floats) if (ImGui.selectable("$p###blend_param:$p", p == current)) pick(p)
            ImGui.endCombo()
        }
        Tooltips.always(strings.getString("$key.tooltip"))
    }

    /**
     * The tree's parameter space: a line of thresholds (1D) or a plane of positions (2D), the motions numbered as in
     * the list and sized by their weight, and the preview marker. Dragging the marker previews the mix; in play mode
     * it moves the character's parameters (live, not saved).
     */
    private fun blendPreview(key: String, def: MotionDef) {
        val (px, py) = controller.blendTrees.previewPoint(key)
        val weights = controller.blendTrees.previewWeights(key) ?: return
        val twoD = def is Blend2DDef
        val xs: FloatArray
        val ys: FloatArray
        when (def) {
            is Blend1DDef -> { xs = FloatArray(def.children.size) { def.children[it].threshold }; ys = FloatArray(xs.size) }
            is Blend2DDef -> { xs = FloatArray(def.children.size) { def.children[it].x }; ys = FloatArray(xs.size) { def.children[it].y } }
            is ClipRef -> return
        }
        val w = ImGui.getContentRegionAvailX().coerceAtLeast(1f)
        val h = if (twoD) minOf(w, ui.em(14f)) else ui.em(2.5f)
        val ox = ImGui.getCursorScreenPosX()
        val oy = ImGui.getCursorScreenPosY()
        ImGui.invisibleButton("##blend_preview", w, h)
        Tooltips.always(strings.getString("lbl.animator_window.blend_preview.tooltip"))
        val bx = BlendPlot.bounds(xs + px)
        val by = if (twoD) BlendPlot.bounds(ys + py) else -1f to 1f
        val pad = ui.em(0.8f)
        fun sx(v: Float) = ox + pad + (v - bx.first) / (bx.second - bx.first) * (w - 2f * pad)
        fun sy(v: Float) = if (twoD) oy + h - pad - (v - by.first) / (by.second - by.first) * (h - 2f * pad) else oy + h * 0.5f
        if (ImGui.isItemActive()) {
            val vx = bx.first + (ImGui.getMousePosX() - ox - pad) / (w - 2f * pad) * (bx.second - bx.first)
            val vy = if (twoD) by.first + (oy + h - pad - ImGui.getMousePosY()) / (h - 2f * pad) * (by.second - by.first) else 0f
            controller.blendTrees.setPreviewPoint(key, vx, vy)
        }
        val draw = ImGui.getWindowDrawList()
        draw.addRectFilled(ox, oy, ox + w, oy + h, ImGui.getColorU32(ImGuiCol.FrameBg))
        val axis = ImGui.getColorU32(ImGuiCol.Border)
        if (twoD) {
            if (0f in bx.first..bx.second) draw.addLine(sx(0f), oy, sx(0f), oy + h, axis)
            if (0f in by.first..by.second) draw.addLine(ox, sy(0f), ox + w, sy(0f), axis)
        } else draw.addLine(ox + pad, sy(0f), ox + w - pad, sy(0f), axis)
        val text = ImGui.getColorU32(ImGuiCol.Text)
        val accent = ImGui.getColorU32(ImGuiCol.CheckMark)
        for (i in xs.indices) {
            val r = ui.em(0.25f) + ui.em(0.35f) * weights[i]
            draw.addCircleFilled(sx(xs[i]), sy(ys[i]), r, if (weights[i] > 0f) accent else axis)
            draw.addText(sx(xs[i]) + r + 2f, sy(ys[i]) - ui.em(1f), text, "${i + 1}")
        }
        val mx = sx(px); val my = sy(py)
        draw.addCircle(mx, my, ui.em(0.45f), ImGui.getColorU32(ImGuiCol.PlotHistogram), 12, 2f)
        val value = if (def is Blend2DDef) strings.getString("lbl.animator_window.blend_value_2d", def.parameterX, px, def.parameterY, py)
        else strings.getString("lbl.animator_window.blend_value", (def as Blend1DDef).parameter, px)
        ui.textWrapped(value)
    }
}
