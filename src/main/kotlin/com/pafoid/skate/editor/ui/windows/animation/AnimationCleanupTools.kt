package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.animation.clipeditor.AnimationEditorController
import com.pafoid.skate.editor.animation.clipeditor.SmoothFilter
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.animation.edit.ReductionTolerance
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiTreeNodeFlags
import imgui.type.ImFloat

/** The Animation editor's cleanup tools for mocap: resample, reduce, smooth, foot lock, mirror, trim, loop seam (ANI-15). */
class AnimationCleanupTools(private val controller: AnimationEditorController, private val strings: StringManager) {
    private val resampleFps = ImFloat(30f)
    private val reduceDeg = ImFloat(0.25f)
    private val reduceMm = ImFloat(1f)
    private var smoothFilter = SmoothFilter.GAUSSIAN
    private val smoothStrength = ImFloat(2f)
    private val footBlend = ImFloat(3f)
    private val seamFrames = ImFloat(5f)

    fun render(clip: SkClip) {
        if (!ImGui.collapsingHeader(strings.label("lbl.animation_editor.cleanup"), ImGuiTreeNodeFlags.DefaultOpen)) return
        val fps = clip.fps
        val r = controller.toolRange()
        ImGui.text(strings.getString("lbl.animation_editor.range", Math.round(r.start * fps), Math.round(r.endInclusive * fps)))
        Tooltips.always(strings.getString("lbl.animation_editor.range.tooltip"))
        if (strings.tipped(ImGui.button(strings.label("btn.animation_editor.range_in")), "btn.animation_editor.range_in")) controller.setRangeStartAtPlayhead()
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("btn.animation_editor.range_out")), "btn.animation_editor.range_out")) controller.setRangeEndAtPlayhead()
        ImGui.beginDisabled(controller.selection.isEmpty())
        if (strings.tipped(ImGui.button(strings.label("btn.animation_editor.range_selection")), "btn.animation_editor.range_selection")) controller.setRangeFromSelection()
        ImGui.endDisabled()
        ImGui.sameLine()
        ImGui.beginDisabled(controller.range == null)
        if (strings.tipped(ImGui.button(strings.label("btn.animation_editor.range_clear")), "btn.animation_editor.range_clear")) controller.clearRange()
        ImGui.endDisabled()
        val bones = controller.selectedBones.size
        MImGui.textDisabled(if (bones > 0) strings.getString("lbl.animation_editor.cleanup_scope_bones", bones) else strings.getString("lbl.animation_editor.cleanup_scope_all"))
        ImGui.separator()

        ImGui.setNextItemWidth(70f)
        ImGui.inputFloat(strings.label("lbl.animation_editor.resample_fps"), resampleFps, 0f, 0f, "%.0f")
        Tooltips.always(strings.getString("lbl.animation_editor.resample_fps.tooltip"))
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("btn.animation_editor.resample")), "btn.animation_editor.resample")) controller.resample(resampleFps.get())

        ImGui.setNextItemWidth(70f)
        ImGui.inputFloat(strings.label("lbl.animation_editor.reduce_deg"), reduceDeg, 0f, 0f, "%.2f")
        Tooltips.always(strings.getString("lbl.animation_editor.reduce_deg.tooltip"))
        ImGui.setNextItemWidth(70f)
        ImGui.inputFloat(strings.label("lbl.animation_editor.reduce_mm"), reduceMm, 0f, 0f, "%.1f")
        Tooltips.always(strings.getString("lbl.animation_editor.reduce_mm.tooltip"))
        if (strings.tipped(ImGui.button(strings.label("btn.animation_editor.reduce")), "btn.animation_editor.reduce")) {
            val mm = reduceMm.get().coerceAtLeast(0f) / 1000f
            controller.reduceKeys(ReductionTolerance(translationMetres = mm, rotationDeg = reduceDeg.get().coerceAtLeast(0f), scale = mm))
        }
        ImGui.separator()

        ImGui.setNextItemWidth(110f)
        val filterKeys = mapOf(SmoothFilter.GAUSSIAN to "lbl.animation_editor.smooth_gaussian", SmoothFilter.ONE_EURO to "lbl.animation_editor.smooth_one_euro")
        if (ImGui.beginCombo(strings.label("lbl.animation_editor.smooth_filter"), strings.getString(filterKeys.getValue(smoothFilter)))) {
            for ((f, k) in filterKeys) if (ImGui.selectable(strings.getString(k), f == smoothFilter)) smoothFilter = f
            ImGui.endCombo()
        }
        Tooltips.always(strings.getString("lbl.animation_editor.smooth_filter.tooltip"))
        ImGui.setNextItemWidth(70f)
        ImGui.inputFloat(strings.label("lbl.animation_editor.smooth_strength"), smoothStrength, 0f, 0f, "%.1f")
        Tooltips.always(strings.getString("lbl.animation_editor.smooth_strength.tooltip"))
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("btn.animation_editor.smooth")), "btn.animation_editor.smooth")) controller.smooth(smoothFilter, smoothStrength.get())
        ImGui.separator()

        ImGui.setNextItemWidth(70f)
        ImGui.inputFloat(strings.label("lbl.animation_editor.foot_blend"), footBlend, 0f, 0f, "%.0f")
        Tooltips.always(strings.getString("lbl.animation_editor.foot_blend.tooltip"))
        val left = controller.legChain(left = true)
        val right = controller.legChain(left = false)
        ImGui.beginDisabled(left == null)
        if (strings.tipped(ImGui.button(strings.label("btn.animation_editor.foot_lock_left")), "btn.animation_editor.foot_lock_left")) controller.footLock(true, footBlend.get())
        ImGui.endDisabled()
        ImGui.sameLine()
        ImGui.beginDisabled(right == null)
        if (strings.tipped(ImGui.button(strings.label("btn.animation_editor.foot_lock_right")), "btn.animation_editor.foot_lock_right")) controller.footLock(false, footBlend.get())
        ImGui.endDisabled()
        if (left == null || right == null) MImGui.textDisabled(strings.getString("lbl.animation_editor.no_legs"))
        ImGui.separator()

        ImGui.beginDisabled(controller.previewRig() == null)
        val mirrored = controller.mirrored
        if (mirrored) ImGui.pushStyleColor(ImGuiCol.Button, ImGui.getColorU32(ImGuiCol.ButtonActive))
        val mirrorLabel = if (mirrored) "${Icons.CHECK} ${strings.getString("btn.animation_editor.mirror")}###mirror" else "${strings.getString("btn.animation_editor.mirror")}###mirror"
        if (strings.tipped(ImGui.button(mirrorLabel), "btn.animation_editor.mirror")) controller.mirror()
        if (mirrored) ImGui.popStyleColor()
        ImGui.endDisabled()
        ImGui.sameLine()
        ImGui.beginDisabled(controller.range == null)
        if (strings.tipped(ImGui.button(strings.label("btn.animation_editor.trim_range")), "btn.animation_editor.trim_range")) controller.trimToRange()
        ImGui.endDisabled()
        ImGui.setNextItemWidth(70f)
        ImGui.inputFloat(strings.label("lbl.animation_editor.seam_frames"), seamFrames, 0f, 0f, "%.0f")
        Tooltips.always(strings.getString("lbl.animation_editor.seam_frames.tooltip"))
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("btn.animation_editor.loop_seam")), "btn.animation_editor.loop_seam")) controller.loopSeam(seamFrames.get())
    }
}
