package com.pafoid.skate.editor.imgui

import imgui.ImGui
import imgui.flag.ImGuiPopupFlags

object EditorInteraction {
    val active: Boolean
        get() = ImGui.isAnyItemActive() || ImGui.getIO().wantTextInput || ImGui.isAnyMouseDown() ||
            ImGui.isPopupOpen("", ImGuiPopupFlags.AnyPopupId or ImGuiPopupFlags.AnyPopupLevel)
}
