package com.pafoid.skate.editor.ui.windows.viewport

import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.ui.actions.EditorActions
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiCol
import java.text.DecimalFormat

object ReplayButtons {
    fun renderOpen(strings: StringManager, size: Float) {
        ImGui.beginDisabled(!EditorViews.replay.canOpen)
        val label = Icons.HISTORY + "##replayOpen"
        if (strings.tippedWith(ImGui.button(label, size, size), "tooltip.viewport_toolbar.replay")) {
            EditorActions.runIfEnabled("play.replay")
        }
        ImGui.endDisabled()
    }

    fun renderExport(strings: StringManager, size: Float) {
        val exporting = EditorViews.replay.isExporting
        ImGui.beginDisabled(!exporting && !EditorViews.replay.canExport)
        if (exporting) {
            ImGui.pushStyleColor(ImGuiCol.Button, 0.7f, 0.1f, 0.1f, 1f)
            ImGui.pushStyleColor(ImGuiCol.ButtonHovered, 0.85f, 0.2f, 0.2f, 1f)
        }
        val clicked = ImGui.button((if (exporting) Icons.STOP else Icons.FILM) + "##replayExport", size, size)
        if (exporting) {
            Tooltips.show(strings, "tooltip.viewport_toolbar.replay_export_cancel")
            ImGui.popStyleColor(2)
        } else {
            val seconds = DecimalFormat("0.#").format(EditorViews.replay.exportSeconds)
            Tooltips.text(strings.getString("tooltip.viewport_toolbar.replay_export", seconds))
        }
        if (clicked) EditorActions.runIfEnabled("play.export_replay")
        ImGui.endDisabled()
    }
}
