package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.animation.clipeditor.AnimationEditorController
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkWarpWindow
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.type.ImInt
import imgui.type.ImString

class AnimationWarpInspector(
    private val controller: AnimationEditorController,
    private val strings: StringManager,
    private val ui: AnimatorUi,
) {
    private val warpName = ImString(64)
    private val warpStartField = ImInt(0)
    private val warpEndField = ImInt(0)
    private var editedWarp: SkWarpWindow? = null

    fun render(clip: SkClip) {
        val w = controller.selectedWarpWindow()
        if (w == null) {
            if (ui.button("btn.animation_editor.warp.add")) controller.addWarpWindow()
            ui.wrapped { MImGui.textDisabled(strings.getString("lbl.animation_editor.warp.none")) }
            return
        }
        if (editedWarp != w || !ImGui.isAnyItemActive()) {
            editedWarp = w
            warpName.set(w.name)
            warpStartField.set(Math.round(w.start * clip.fps))
            warpEndField.set(Math.round(w.end * clip.fps))
        }
        ui.textWrapped(strings.getString("lbl.animation_editor.warp.title", w.name))
        if (warpNameRow(w)) return
        if (ui.frameField("lbl.animation_editor.warp.start", warpStartField)) {
            controller.setWarpRange(w.name, warpStartField.get() / clip.fps, w.end)
        }
        if (ui.frameField("lbl.animation_editor.warp.end", warpEndField)) {
            controller.setWarpRange(w.name, w.start, warpEndField.get() / clip.fps)
        }
        warpAxes(w)
        warpPreview()
    }

    private fun warpAxes(w: SkWarpWindow) {
        val horizontal = ui.labeledCheckbox("lbl.animation_editor.warp.horizontal", w.horizontal)
        val vertical = ui.labeledCheckbox("lbl.animation_editor.warp.vertical", w.vertical)
        val yaw = ui.labeledCheckbox("lbl.animation_editor.warp.yaw", w.yaw)
        if (horizontal || vertical || yaw) {
            controller.setWarpAxes(w.name, w.horizontal != horizontal, w.vertical != vertical, w.yaw != yaw)
        }
    }

    private fun warpNameRow(w: SkWarpWindow): Boolean {
        val renameWidth = ui.buttonWidth(strings.getString("btn.animation_editor.warp.rename"))
        val row = ui.trailing(listOf(renameWidth, ui.buttonWidth(Icons.TRASH)))
        ImGui.inputText("##anim_warp_name", warpName)
        Tooltips.text(strings.getString("lbl.animation_editor.warp.name.tooltip"))
        row.next()
        if (ui.button("btn.animation_editor.warp.rename")) controller.renameWarpWindow(w.name, warpName.get())
        row.next()
        val trash = ImGui.button("${Icons.TRASH}##anim_warp_delete")
        val deleted = strings.tippedWith(trash, "btn.animation_editor.warp.delete.tooltip")
        if (deleted) controller.removeWarpWindow(w.name)
        return deleted
    }

    private fun warpPreview() {
        val target = controller.warpPreviewOffset
        val offset = floatArrayOf(target.x, target.y, target.z)
        ui.labelAbove("lbl.animation_editor.warp.preview") {
            ImGui.dragFloat3(it, offset, METRES_PER_PIXEL, -MAX_OFFSET, MAX_OFFSET, "%.2f")
            target.set(offset[0], offset[1], offset[2])
        }
        val turn = floatArrayOf(controller.warpPreviewTurn)
        ImGui.sliderFloat(ui.labeled("lbl.animation_editor.warp.turn"), turn, -MAX_TURN, MAX_TURN, "%.0f")
        controller.warpPreviewTurn = turn[0]
        Tooltips.text(strings.getString("lbl.animation_editor.warp.turn.tooltip"))
        if (controller.warpPath()?.moves == false) {
            ui.wrapped { MImGui.warningText(strings.getString("lbl.animation_editor.warp.no_root_motion")) }
        }
    }

    private companion object {
        const val METRES_PER_PIXEL = 0.01f
        const val MAX_OFFSET = 3f
        const val MAX_TURN = 90f
    }
}
