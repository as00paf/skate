package com.pafoid.skate.editor.ui.windows.rendergraph

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui

internal fun renderGraphProblems(strings: StringManager, problems: List<String>) {
    if (problems.isEmpty()) return
    MImGui.errorText("${Icons.WARNING} ${strings.getString("lbl.render_graph.problems", problems.size)}")
    Tooltips.text(strings.getString("tooltip.render_graph.problems"))
    val lines = problems.size.coerceAtMost(MAX_VISIBLE_PROBLEMS)
    val height = lines * ImGui.getTextLineHeightWithSpacing() + ImGui.getStyle().windowPaddingY * 2
    if (ImGui.beginChild("##rg_problems", 0f, height, true)) problems.forEach(MImGui::wrappedText)
    ImGui.endChild()
}

private const val MAX_VISIBLE_PROBLEMS = 4
