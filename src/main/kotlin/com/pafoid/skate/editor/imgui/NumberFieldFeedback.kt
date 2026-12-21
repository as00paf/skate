package com.pafoid.skate.editor.imgui

import imgui.ImGui
import imgui.flag.ImGuiKey

/** Tells the user when text typed into a number field was rejected, since ImGui silently keeps the old value. */
internal object NumberFieldFeedback {
    private const val SHOW_SECONDS = 2.0
    private val typedLetter = HashSet<Int>()
    private val rejectedUntil = HashMap<Int, Double>()

    /** Call right after a drag/input number widget, before any other item is submitted. */
    fun afterField() {
        val id = ImGui.getItemID()
        val now = ImGui.getTime()
        if (ImGui.isItemActive() && ImGui.getIO().getWantTextInput() && letterPressed()) typedLetter.add(id)
        if (ImGui.isItemDeactivated() && typedLetter.remove(id) && !ImGui.isItemDeactivatedAfterEdit()) {
            rejectedUntil[id] = now + SHOW_SECONDS
        }
        val until = rejectedUntil[id] ?: return
        if (now > until) {
            rejectedUntil.remove(id)
            return
        }
        val min = ImGui.getItemRectMin()
        val max = ImGui.getItemRectMax()
        ImGui.getWindowDrawList().addRect(min.x, min.y, max.x, max.y, ERROR_COLOR, 3f, 0, 2f)
        MImGui.strings?.getString("inspector.number.invalid")?.let { Tooltips.always(it) }
    }

    private fun letterPressed(): Boolean {
        if (ImGui.getIO().getKeyCtrl()) return false
        return (0 until 26).any { it != 4 && ImGui.isKeyPressed(ImGuiKey.A + it) }
    }

    private val ERROR_COLOR = ImGui.colorConvertFloat4ToU32(0.9f, 0.2f, 0.2f, 1f)
}
