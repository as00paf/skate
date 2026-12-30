package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.automation.UiKeyTrace
import imgui.ImGui
import imgui.flag.ImGuiKey
import imgui.flag.ImGuiPopupFlags

object ContextMenu {
    fun beginItem(id: String): Boolean = closingOnEscape(ImGui.beginPopupContextItem(id))

    fun beginWindow(id: String): Boolean = closingOnEscape(ImGui.beginPopupContextWindow(id))

    fun beginEmptySpace(id: String): Boolean = closingOnEscape(
        ImGui.beginPopupContextWindow(id, ImGuiPopupFlags.MouseButtonRight or ImGuiPopupFlags.NoOpenOverItems),
    )

    fun begin(id: String): Boolean = closingOnEscape(ImGui.beginPopup(id))

    private fun closingOnEscape(open: Boolean): Boolean {
        if (open && ImGui.isKeyPressed(ImGuiKey.Escape, false)) {
            UiKeyTrace.shortcutFired()
            ImGui.closeCurrentPopup()
        }
        return open
    }
}
