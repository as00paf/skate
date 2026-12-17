package com.pafoid.skate.editor.ui.windows.viewport

import com.pafoid.skate.editor.events.PlayModeAction
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiCol

/** The Game View toolbar's Record input button: red while a take runs, greyed where Play cannot start. */
object RecordInputButton {
    fun render(
        stringManager: StringManager,
        eventSystem: EventSystem,
        recording: Boolean,
        canStart: Boolean,
        size: Float,
    ) {
        ImGui.beginDisabled(!recording && !canStart)
        if (recording) {
            ImGui.pushStyleColor(ImGuiCol.Button, 0.7f, 0.1f, 0.1f, 1f)
            ImGui.pushStyleColor(ImGuiCol.ButtonHovered, 0.85f, 0.2f, 0.2f, 1f)
        }
        val tooltipKey =
            if (recording) "tooltip.viewport_toolbar.record_input_stop" else "tooltip.viewport_toolbar.record_input"
        if (stringManager.tippedWith(ImGui.button(Icons.CIRCLE + "##recordInput", size, size), tooltipKey)) {
            eventSystem.publish(PlayModeAction.ToggleInputRecording)
        }
        if (recording) ImGui.popStyleColor(2)
        ImGui.endDisabled()
    }
}
