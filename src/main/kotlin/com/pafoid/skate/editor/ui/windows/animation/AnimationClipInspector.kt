package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.animation.clipeditor.AnimationEditorController
import com.pafoid.skate.editor.imgui.NumberFields
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.animation.edit.KeyRef
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.eulerDegToQuat
import com.pafoid.skate.engine.animation.edit.quatToEulerDeg
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.type.ImFloat
import imgui.type.ImInt
import imgui.type.ImString
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs

class AnimationClipInspector(
    private val controller: AnimationEditorController,
    private val strings: StringManager,
    private val ui: AnimatorUi,
) {
    private val cleanup = AnimationCleanupTools(controller, strings, ui)
    private val warp = AnimationWarpInspector(controller, strings, ui)
    private val eventName = ImString(128)
    private val scaleFactor = ImFloat(1f)
    private val durationField = ImFloat(1f)
    private val fpsField = ImFloat(30f)
    private val valueField = FloatArray(3)
    private val keyFrameField = ImInt(0)
    private var editedKey: KeyRef? = null

    fun render(clip: SkClip) {
        keys(clip)
        ImGui.separator()
        event(clip)
        ImGui.separator()
        warp.render(clip)
        ImGui.separator()
        clipFields(clip)
        cleanup.render(clip)
    }

    private fun keys(clip: SkClip) {
        val key = controller.singleKey
        if (key != null) {
            singleKey(clip, key)
        } else if (controller.selection.size > 1) {
            ui.textWrapped(strings.getString("lbl.animation_editor.keys_selected", controller.selection.size))
            val scaled = ui.fieldWithButton("lbl.animation_editor.scale_factor", "btn.animation_editor.scale") {
                ImGui.inputFloat(it, scaleFactor, 0f, 0f, "%.2f")
            }
            if (scaled) controller.scaleSelection(scaleFactor.get())
        }
        if (controller.selection.isNotEmpty()) {
            if (strings.tippedWith(ImGui.button(Icons.COPY), "btn.animation_editor.copy")) controller.copySelection()
            ImGui.sameLine()
            val delete = ImGui.button(Icons.TRASH)
            if (strings.tippedWith(delete, "btn.animation_editor.delete_keys")) controller.deleteSelectedKeys()
            ImGui.sameLine()
        }
        ImGui.beginDisabled(!controller.canPaste)
        if (strings.tippedWith(ImGui.button(Icons.PASTE), "btn.animation_editor.paste")) controller.paste()
        ImGui.endDisabled()
    }

    private fun singleKey(clip: SkClip, ref: KeyRef) {
        val key = clip.track(ref.bone, ref.path)?.keys?.firstOrNull { abs(it.time - ref.time) < SAME_TIME } ?: return
        val rotation = ref.path == AnimationPath.ROTATION
        if (editedKey != ref || !ImGui.isAnyItemActive()) {
            editedKey = ref
            keyFrameField.set(Math.round(ref.time * clip.fps))
            showValue(key.value, rotation)
        }
        ui.textWrapped("${ref.bone} ${PATH_LETTER.getValue(ref.path)}")
        if (ui.frameField("lbl.animation_editor.key_frame", keyFrameField)) {
            controller.setKeyTime(ref, keyFrameField.get() / clip.fps)
        }
        val valueKey = if (rotation) "lbl.animation_editor.key_rotation" else "lbl.animation_editor.key_value"
        val speed = if (rotation) DEGREES_PER_PIXEL else METRES_PER_PIXEL
        val edited = ui.labelAbove(valueKey) { NumberFields.dragFloat3(it, valueField, speed) }
        if (edited) controller.setKeyValue(ref, enteredValue(rotation))
    }

    private fun showValue(value: List<Float>, rotation: Boolean) {
        if (rotation) {
            val e = quatToEulerDeg(Quaternionf(value[0], value[1], value[2], value[3]))
            valueField[0] = e.x
            valueField[1] = e.y
            valueField[2] = e.z
        } else {
            for (i in valueField.indices) valueField[i] = value[i]
        }
    }

    private fun enteredValue(rotation: Boolean): FloatArray {
        if (!rotation) return valueField.copyOf()
        val q = eulerDegToQuat(Vector3f(valueField[0], valueField[1], valueField[2]))
        return floatArrayOf(q.x, q.y, q.z, q.w)
    }

    private fun event(clip: SkClip) {
        ImGui.setNextItemWidth(-1f)
        ImGui.inputTextWithHint("##anim_event_name", strings.getString("lbl.animation_editor.event_hint"), eventName)
        if (ui.button("btn.animation_editor.add_event")) controller.addEvent(eventName.get())
        val index = controller.selectedEvent ?: return
        val selected = clip.events.getOrNull(index) ?: return
        val frame = Math.round(selected.time * clip.fps)
        ui.textWrapped(strings.getString("lbl.animation_editor.event_at", selected.name, frame))
        if (ui.button("btn.animation_editor.rename_event")) controller.renameEvent(index, eventName.get())
        ImGui.sameLine()
        val delete = ImGui.button("${Icons.TRASH}##anim_event_delete")
        if (strings.tippedWith(delete, "btn.animation_editor.delete_event")) controller.deleteEvent(index)
    }

    private fun clipFields(clip: SkClip) {
        if (!ImGui.isAnyItemActive()) {
            durationField.set(clip.duration)
            fpsField.set(clip.fps)
        }
        ImGui.inputFloat(ui.labeled("lbl.animation_editor.duration"), durationField, 0.1f, 1f, "%.3f")
        Tooltips.text(strings.getString("lbl.animation_editor.duration.tooltip"))
        if (ui.button("btn.animation_editor.retime")) controller.retimeClip(durationField.get())
        if (ui.flowButton("btn.animation_editor.trim")) controller.setDuration(durationField.get())
        ImGui.inputFloat(ui.labeled("lbl.animation_editor.fps"), fpsField, 1f, 10f, "%.0f")
        Tooltips.text(strings.getString("lbl.animation_editor.fps.tooltip"))
        if (ImGui.isItemDeactivatedAfterEdit()) controller.setFps(fpsField.get())
    }

    private companion object {
        const val SAME_TIME = 1e-4f
        const val DEGREES_PER_PIXEL = 0.5f
        const val METRES_PER_PIXEL = 0.01f
    }
}
