package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.EnterField
import com.pafoid.skate.editor.imgui.textBuffer
import imgui.ImGui
import imgui.flag.ImGuiFocusedFlags
import imgui.flag.ImGuiInputTextFlags
import imgui.flag.ImGuiKey

private const val MIN_WIDTH = 150f

internal class InlineNameField(private val label: String, initial: String, private val commit: (String) -> Unit) {
    private val name = textBuffer(initial)
    private var opening = true

    fun render(): Boolean {
        ImGui.pushID("inline_name")
        ImGui.alignTextToFramePadding()
        ImGui.text(label)
        ImGui.sameLine()
        ImGui.setNextItemWidth(maxOf(MIN_WIDTH, ImGui.getContentRegionAvailX()))
        if (opening) ImGui.setKeyboardFocusHere()
        val entered = EnterField.input("##name", name, flags = ImGuiInputTextFlags.AutoSelectAll)
        UiProbe.item("project.inline_name", label, value = name.get())
        if (opening) ImGui.setScrollHereY(1f)
        opening = false
        ImGui.popID()

        val typed = name.get().trim()
        if (entered && typed.isNotEmpty()) commit(typed)
        return entered || escaped()
    }

    private fun escaped(): Boolean =
        ImGui.isKeyPressed(ImGuiKey.Escape) && ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows)
}
