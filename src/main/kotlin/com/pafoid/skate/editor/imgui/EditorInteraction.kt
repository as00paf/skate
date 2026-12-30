package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.automation.UiKeyTrace
import imgui.ImGui
import imgui.flag.ImGuiKey
import imgui.flag.ImGuiPopupFlags

object EditorInteraction {
    val active: Boolean
        get() = ImGui.isAnyItemActive() || ImGui.getIO().wantTextInput || ImGui.isAnyMouseDown() || popupOpen

    val popupOpen: Boolean
        get() = ImGui.isPopupOpen("", ImGuiPopupFlags.AnyPopupId or ImGuiPopupFlags.AnyPopupLevel)

    fun closeMenuOnEscape() {
        if (!ImGui.isKeyPressed(ImGuiKey.Escape, false)) return
        UiKeyTrace.shortcutFired()
        ImGui.closeCurrentPopup()
    }
}
