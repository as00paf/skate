package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.animation.clipeditor.AnimationEditorController
import com.pafoid.skate.editor.animation.clipeditor.IkWeightGraph
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkIkCurve
import com.pafoid.skate.engine.animation.edit.sampleWeight
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiInputTextFlags
import imgui.flag.ImGuiMouseButton
import imgui.type.ImInt
import imgui.type.ImString
import kotlin.math.abs

private const val RENAME_FLAGS = ImGuiInputTextFlags.AutoSelectAll or ImGuiInputTextFlags.EnterReturnsTrue

/** Width of the weight labels left of the graph. */
private const val AXIS_W = 48f

/**
 * The Animation editor's IK weights tab (ANI-32): one curve per `IkSetup` chain, weight 0..1 over the clip. Pick or
 * add a chain, then key the weight at the playhead, drag keys (time and weight), double-click to add one, or edit the
 * selected key's frame and weight below the graph. Every edit is undoable.
 */
class AnimationIkCurveEditor(
    private val controller: AnimationEditorController,
    private val strings: StringManager,
    private val clipTimeline: ClipTimeline,
) {
    private val newChain = ImString(64)
    private val renameField = ImString(64)
    private val keyFrame = ImInt(0)
    private val keyWeight = floatArrayOf(1f)
    private var editedKey: Pair<String, Float>? = null

    fun render(clip: SkClip) {
        val curve = controller.shownIkCurve()
        toolbar(clip, curve)
        if (curve == null) {
            MImGui.textDisabled(strings.getString("lbl.animation_editor.ik.empty"))
            return
        }
        keyRow(clip, curve)
        graph(clip, curve)
    }

    private fun toolbar(clip: SkClip, curve: SkIkCurve?) {
        ImGui.setNextItemWidth(160f)
        if (ImGui.beginCombo(strings.label("lbl.animation_editor.ik.chain"), curve?.chain ?: strings.getString("lbl.animation_editor.ik.none"))) {
            for (c in clip.ikCurves) if (ImGui.selectable(c.chain, c.chain == curve?.chain)) {
                controller.ikCurveChain = c.chain
                controller.selectIkKey(null)
            }
            ImGui.endCombo()
        }
        Tooltips.always(strings.getString("lbl.animation_editor.ik.chain.tooltip"))
        ImGui.sameLine()
        if (strings.tippedWith(ImGui.button("${Icons.PLUS}##ik_add"), "btn.animation_editor.ik.add.tooltip")) ImGui.openPopup("##ik_add_popup")
        if (ImGui.beginPopup("##ik_add_popup")) {
            for (name in controller.ikChainSuggestions()) {
                if (ImGui.selectable(name)) { controller.addIkCurve(name); ImGui.closeCurrentPopup() }
            }
            ImGui.separator()
            ImGui.setNextItemWidth(160f)
            ImGui.inputTextWithHint("##ik_new_chain", strings.getString("lbl.animation_editor.ik.chain_hint"), newChain)
            ImGui.sameLine()
            ImGui.beginDisabled(newChain.get().isBlank() || clip.ikCurve(newChain.get().trim()) != null)
            if (strings.tipped(ImGui.button(strings.label("btn.animation_editor.ik.create")), "btn.animation_editor.ik.create")) {
                controller.addIkCurve(newChain.get())
                newChain.set("")
                ImGui.closeCurrentPopup()
            }
            ImGui.endDisabled()
            ImGui.endPopup()
        }
        if (curve == null) return
        ImGui.sameLine()
        if (ImGui.checkbox(strings.label("lbl.animation_editor.ik.smooth"), curve.smooth)) controller.setIkCurveSmooth(curve.chain, !curve.smooth)
        Tooltips.always(strings.getString("lbl.animation_editor.ik.smooth.tooltip"))
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("btn.animation_editor.ik.key")), "btn.animation_editor.ik.key")) controller.keyIkWeight(curve.chain)
        ImGui.sameLine()
        if (strings.tippedWith(ImGui.button("${Icons.EDIT}##ik_rename"), "btn.animation_editor.ik.rename.tooltip")) {
            renameField.set(curve.chain)
            ImGui.openPopup("##ik_rename_popup")
        }
        if (ImGui.beginPopup("##ik_rename_popup")) {
            ImGui.setNextItemWidth(160f)
            // Enter applies, like Create; a blank, unchanged or taken name greys Rename instead of doing nothing.
            val entered = ImGui.inputText("##ik_rename_field", renameField, RENAME_FLAGS)
            ImGui.sameLine()
            val valid = controller.canRenameIkCurve(curve.chain, renameField.get())
            ImGui.beginDisabled(!valid)
            val clicked = strings.tipped(ImGui.button(strings.label("btn.animation_editor.ik.rename_ok")), "btn.animation_editor.ik.rename_ok")
            ImGui.endDisabled()
            if (valid && (clicked || entered)) {
                controller.renameIkCurve(curve.chain, renameField.get())
                ImGui.closeCurrentPopup()
            }
            ImGui.endPopup()
        }
        ImGui.sameLine()
        if (strings.tippedWith(ImGui.button("${Icons.TRASH}##ik_remove"), "btn.animation_editor.ik.remove.tooltip")) controller.removeIkCurve(curve.chain)
        ImGui.sameLine()
        ImGui.text(strings.getString("lbl.animation_editor.ik.at_playhead", "%.2f".format(curve.sample(controller.time))))
    }

    /** Frame and weight of the selected key. */
    private fun keyRow(clip: SkClip, curve: SkIkCurve) {
        val index = controller.selectedIkKey
        if (index == null) {
            MImGui.textDisabled(strings.getString("lbl.animation_editor.ik.no_key"))
            return
        }
        val key = curve.keys[index]
        val id = curve.chain to key.time
        if (editedKey != id || !ImGui.isAnyItemActive()) {
            editedKey = id
            keyFrame.set(Math.round(key.time * clip.fps))
            keyWeight[0] = key.weight
        }
        ImGui.setNextItemWidth(110f)
        ImGui.inputInt(strings.label("lbl.animation_editor.ik.key_frame"), keyFrame)
        Tooltips.always(strings.getString("lbl.animation_editor.ik.key_frame.tooltip"))
        if (ImGui.isItemDeactivatedAfterEdit()) controller.setIkKey(curve.chain, key.time, keyFrame.get() / clip.fps, key.weight)
        ImGui.sameLine()
        ImGui.setNextItemWidth(160f)
        ImGui.sliderFloat(strings.label("lbl.animation_editor.ik.key_weight"), keyWeight, 0f, 1f, "%.2f")
        Tooltips.always(strings.getString("lbl.animation_editor.ik.key_weight.tooltip"))
        if (ImGui.isItemDeactivatedAfterEdit()) controller.setIkKey(curve.chain, key.time, key.time, keyWeight[0])
        ImGui.sameLine()
        if (strings.tippedWith(ImGui.button("${Icons.TRASH}##ik_delete_key"), "btn.animation_editor.ik.delete_key.tooltip")) controller.deleteIkKey(curve.chain, key.time)
    }

    private fun graph(clip: SkClip, curve: SkIkCurve) {
        val draw = ImGui.getWindowDrawList()
        val x0 = ImGui.getCursorScreenPosX()
        val y0 = ImGui.getCursorScreenPosY()
        val width = ImGui.getContentRegionAvailX()
        val height = ImGui.getContentRegionAvailY()
        val keysX = x0 + AXIS_W
        val keysW = (width - AXIS_W).coerceAtLeast(50f)
        clipTimeline.fitOnce(clip.duration, keysW)
        clipTimeline.ruler(clip, keysX, y0, keysW)

        val top = y0 + RULER_H
        val plotH = (height - RULER_H).coerceAtLeast(40f)
        ImGui.setCursorScreenPos(x0, top)
        ImGui.invisibleButton("##ik_graph", width.coerceAtLeast(1f), plotH)
        val hovered = ImGui.isItemHovered()
        val graph = IkWeightGraph(top, plotH)
        val timeline = clipTimeline.timeline
        draw.pushClipRect(x0, top, x0 + width, top + plotH, true)
        draw.addRectFilled(x0, top, x0 + width, top + plotH, ImGui.getColorU32(0.11f, 0.11f, 0.13f, 1f))
        for (w in floatArrayOf(0f, 0.5f, 1f)) {
            val y = graph.weightToY(w)
            draw.addLine(keysX, y, x0 + width, y, ImGui.getColorU32(1f, 1f, 1f, if (w == 0.5f) 0.06f else 0.18f))
            draw.addText(x0 + 2f, y - 7f, ImGui.getColorU32(0.6f, 0.6f, 0.6f, 1f), "%.1f".format(w))
        }
        val endX = timeline.timeToX(clip.duration, keysX)
        draw.addLine(endX, top, endX, top + plotH, ImGui.getColorU32(0.5f, 0.5f, 0.5f, 1f))

        // The curve, sampled every 3 pixels over the visible part of the clip.
        val color = ImGui.getColorU32(0.95f, 0.6f, 0.2f, 1f)
        val t0 = timeline.xToTime(keysX, keysX).coerceAtLeast(0f)
        val t1 = timeline.xToTime(keysX + keysW, keysX).coerceAtMost(clip.duration)
        if (t1 > t0) {
            val steps = (keysW / 3f).toInt().coerceAtLeast(2)
            val sampler = curve.toSampler()
            var px = 0f
            var py = 0f
            for (i in 0..steps) {
                val t = t0 + (t1 - t0) * i / steps
                val x = timeline.timeToX(t, keysX)
                val y = graph.weightToY(sampler?.let { sampleWeight(it, t) } ?: 1f)
                if (i > 0) draw.addLine(px, py, x, y, color, 1.5f)
                px = x; py = y
            }
        }

        val mouseX = ImGui.getMousePosX()
        val mouseY = ImGui.getMousePosY()
        val selected = controller.selectedIkKey
        var hit = -1
        curve.keys.forEachIndexed { i, k ->
            val x = timeline.timeToX(k.time, keysX)
            val y = graph.weightToY(k.weight)
            val c = if (i == selected) ImGui.getColorU32(1f, 0.85f, 0.25f, 1f) else ImGui.getColorU32(0.95f, 0.95f, 0.95f, 1f)
            draw.addQuadFilled(x, y - 5f, x + 5f, y, x, y + 5f, x - 5f, y, c)
            if (hovered && hit < 0 && abs(mouseX - x) <= 6f && abs(mouseY - y) <= 6f) hit = i
        }
        val px = timeline.timeToX(controller.time, keysX)
        if (px >= keysX && px <= keysX + keysW) draw.addLine(px, top, px, top + plotH, ImGui.getColorU32(1f, 0.3f, 0.3f, 1f), 1.5f)
        draw.popClipRect()

        val mouseTime = timeline.xToTime(mouseX, keysX)
        when {
            hovered && ImGui.isMouseDoubleClicked(ImGuiMouseButton.Left) && hit < 0 -> {
                controller.seek(mouseTime)
                controller.keyIkWeight(curve.chain, graph.yToWeight(mouseY))
            }
            ImGui.isItemActivated() && hit >= 0 -> controller.beginIkKeyDrag(curve.chain, curve.keys[hit].time)
            ImGui.isItemActivated() -> { controller.selectIkKey(null); controller.seek(mouseTime) }
        }
        if (controller.dragging) {
            if (ImGui.isMouseDown(ImGuiMouseButton.Left)) controller.dragIkKeyTo(mouseTime, graph.yToWeight(mouseY)) else controller.endDrag()
        }
        if (hovered && hit >= 0) {
            val k = curve.keys[hit]
            Tooltips.always(strings.getString("lbl.animation_editor.ik.key_tooltip", curve.chain, Math.round(k.time * clip.fps), "%.2f".format(k.weight)))
        }
        if (hovered && ctrlWheel()) timeline.zoom(if (ImGui.getIO().mouseWheel > 0f) 1.2f else 1f / 1.2f, mouseX, keysX)
        timeline.clampScroll(clip.duration, keysW)
    }

    private fun ctrlWheel() = ImGui.getIO().keyCtrl && ImGui.getIO().mouseWheel != 0f
}
