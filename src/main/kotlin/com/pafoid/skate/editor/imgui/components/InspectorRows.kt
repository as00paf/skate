package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui

/**
 * One inspector row of the water and wind sections through the shared row layout ([MImGui.row]): the label column
 * adapts to the width and the row stacks in a narrow dock.
 */
internal inline fun inspectorRow(strings: StringManager, id: String, labelKey: String, crossinline widget: () -> Unit) {
    MImGui.row(strings.getString(labelKey), id, labelExtra = { Tooltips.showIfPresent(strings, labelKey + Tooltips.SUFFIX) }) {
        widget()
        Tooltips.showIfPresent(strings, labelKey + Tooltips.SUFFIX)
    }
}

internal fun wrappedHint(text: String) {
    ImGui.beginDisabled()
    ImGui.textWrapped(text)
    ImGui.endDisabled()
}

internal fun wrappedWarning(text: String) {
    ImGui.pushTextWrapPos(0f)
    MImGui.warningText("${Icons.INFO} $text")
    ImGui.popTextWrapPos()
}

internal fun sectionHeader(title: String) {
    ImGui.spacing()
    ImGui.pushTextWrapPos(0f)
    ImGui.textUnformatted(title)
    ImGui.popTextWrapPos()
    ImGui.separator()
}
