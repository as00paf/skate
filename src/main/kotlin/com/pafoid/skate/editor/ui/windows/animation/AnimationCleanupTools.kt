package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.animation.clipeditor.AnimationEditorController
import com.pafoid.skate.editor.animation.clipeditor.SmoothFilter
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.engine.animation.edit.ReductionTolerance
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiTreeNodeFlags
import imgui.type.ImFloat

class AnimationCleanupTools(
    private val controller: AnimationEditorController,
    private val strings: StringManager,
    private val ui: AnimatorUi,
) {
    private val resampleFps = ImFloat(30f)
    private val reduceDeg = ImFloat(0.25f)
    private val reduceMm = ImFloat(1f)
    private var smoothFilter = SmoothFilter.GAUSSIAN
    private val smoothStrength = ImFloat(2f)
    private val footBlend = ImFloat(3f)
    private val seamFrames = ImFloat(5f)

    fun render(clip: SkClip) {
        val key = "lbl.animation_editor.cleanup"
        if (!MImGui.collapsingHeader(key, strings.label(key), ImGuiTreeNodeFlags.DefaultOpen)) return
        range(clip)
        ImGui.separator()
        resampleAndReduce()
        ImGui.separator()
        smooth()
        ImGui.separator()
        footLock()
        ImGui.separator()
        mirrorAndLoop()
    }

    private fun range(clip: SkClip) {
        val r = controller.toolRange()
        val first = Math.round(r.start * clip.fps)
        val last = Math.round(r.endInclusive * clip.fps)
        ui.textWrapped(strings.getString("lbl.animation_editor.range", first, last))
        Tooltips.text(strings.getString("lbl.animation_editor.range.tooltip"))
        if (ui.button("btn.animation_editor.range_in")) controller.setRangeStartAtPlayhead()
        if (ui.flowButton("btn.animation_editor.range_out")) controller.setRangeEndAtPlayhead()
        ImGui.beginDisabled(controller.selection.isEmpty())
        if (ui.button("btn.animation_editor.range_selection")) controller.setRangeFromSelection()
        ImGui.endDisabled()
        ImGui.beginDisabled(controller.range == null)
        if (ui.flowButton("btn.animation_editor.range_clear")) controller.clearRange()
        ImGui.endDisabled()
        val bones = controller.selectedBones.size
        val scope = when (bones) {
            0 -> strings.getString("lbl.animation_editor.cleanup_scope_all")
            else -> strings.getString("lbl.animation_editor.cleanup_scope_bones", bones)
        }
        ui.wrapped { MImGui.textDisabled(scope) }
    }

    private fun resampleAndReduce() {
        if (ui.fieldWithButton("lbl.animation_editor.resample_fps", "btn.animation_editor.resample") { number(it, resampleFps, "%.0f") }) {
            controller.resample(resampleFps.get())
        }
        field("lbl.animation_editor.reduce_deg", reduceDeg, "%.2f")
        field("lbl.animation_editor.reduce_mm", reduceMm, "%.1f")
        if (ui.button("btn.animation_editor.reduce")) {
            val mm = reduceMm.get().coerceAtLeast(0f) / 1000f
            controller.reduceKeys(ReductionTolerance(translationMetres = mm, rotationDeg = reduceDeg.get().coerceAtLeast(0f), scale = mm))
        }
    }

    private fun smooth() {
        val filterKeys = mapOf(SmoothFilter.GAUSSIAN to "lbl.animation_editor.smooth_gaussian", SmoothFilter.ONE_EURO to "lbl.animation_editor.smooth_one_euro")
        if (ImGui.beginCombo(ui.labeled("lbl.animation_editor.smooth_filter"), strings.getString(filterKeys.getValue(smoothFilter)))) {
            for ((f, k) in filterKeys) if (ImGui.selectable(strings.getString(k), f == smoothFilter)) smoothFilter = f
            ImGui.endCombo()
        }
        Tooltips.text(strings.getString("lbl.animation_editor.smooth_filter.tooltip"))
        if (ui.fieldWithButton("lbl.animation_editor.smooth_strength", "btn.animation_editor.smooth") { number(it, smoothStrength, "%.1f") }) {
            controller.smooth(smoothFilter, smoothStrength.get())
        }
    }

    private fun footLock() {
        field("lbl.animation_editor.foot_blend", footBlend, "%.0f")
        val left = controller.legChain(left = true)
        val right = controller.legChain(left = false)
        ImGui.beginDisabled(left == null)
        if (ui.button("btn.animation_editor.foot_lock_left")) controller.footLock(true, footBlend.get())
        ImGui.endDisabled()
        ImGui.beginDisabled(right == null)
        if (ui.flowButton("btn.animation_editor.foot_lock_right")) controller.footLock(false, footBlend.get())
        ImGui.endDisabled()
        if (left == null || right == null) {
            ui.wrapped { MImGui.textDisabled(strings.getString("lbl.animation_editor.no_legs")) }
        }
    }

    private fun mirrorAndLoop() {
        ImGui.beginDisabled(controller.previewRig() == null)
        val mirrored = controller.mirrored
        if (mirrored) ImGui.pushStyleColor(ImGuiCol.Button, ImGui.getColorU32(ImGuiCol.ButtonActive))
        if (ui.button("btn.animation_editor.mirror", if (mirrored) Icons.CHECK else null)) controller.mirror()
        if (mirrored) ImGui.popStyleColor()
        ImGui.endDisabled()
        ImGui.beginDisabled(controller.range == null)
        if (ui.flowButton("btn.animation_editor.trim_range")) controller.trimToRange()
        ImGui.endDisabled()
        if (ui.fieldWithButton("lbl.animation_editor.seam_frames", "btn.animation_editor.loop_seam") { number(it, seamFrames, "%.0f") }) {
            controller.loopSeam(seamFrames.get())
        }
    }

    private fun field(key: String, value: ImFloat, format: String) {
        number(ui.labeled(key), value, format)
        Tooltips.text(strings.getString("$key.tooltip"))
    }

    private fun number(label: String, value: ImFloat, format: String) {
        ImGui.inputFloat(label, value, 0f, 0f, format)
    }
}
