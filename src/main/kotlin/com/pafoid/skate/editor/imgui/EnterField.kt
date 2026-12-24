package com.pafoid.skate.editor.imgui

import imgui.ImGui
import imgui.flag.ImGuiKey
import imgui.type.ImString

object EnterField {
    fun input(id: String, text: ImString, hint: String = "", flags: Int = 0): Boolean {
        ImGui.inputTextWithHint(id, hint, text, flags)
        val enter = ImGui.isKeyPressed(ImGuiKey.Enter) || ImGui.isKeyPressed(ImGuiKey.KeypadEnter)
        return enter && ImGui.isItemDeactivated()
    }
}
