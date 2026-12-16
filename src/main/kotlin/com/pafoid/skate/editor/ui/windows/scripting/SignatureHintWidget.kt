package com.pafoid.skate.editor.ui.windows.scripting

import com.pafoid.skate.editor.scripting.SignatureHints
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.scripting.completion.SignatureHelp
import imgui.ImGui
import imgui.flag.ImGuiCond
import imgui.flag.ImGuiWindowFlags

/**
 * Draws a [SignatureHelp] as a small window just above the caret: the signature with the active parameter
 * highlighted, its documentation and "Parameter i of n". [lastShown] keeps what the last frame drew, for tests.
 */
class SignatureHintWidget(private val strings: StringManager) {
    /** The lines drawn by the last [render] call; empty when nothing was drawn. */
    var lastShown: List<String> = emptyList()
        private set

    /** [caretX], [caretTopY]: screen position of the caret line's top-left; the window's bottom sits on it. */
    fun render(help: SignatureHelp?, caretX: Float, caretTopY: Float) {
        if (help == null) {
            lastShown = emptyList()
            return
        }
        val lines = ArrayList<String>()
        ImGui.setNextWindowPos(caretX, caretTopY - 2f, ImGuiCond.Always, 0f, 1f)
        if (ImGui.begin(WINDOW_ID, FLAGS)) {
            val range = SignatureHints.activeRange(help)
            if (range == null) {
                ImGui.textUnformatted(help.label)
            } else {
                val before = help.label.substring(0, range.first)
                if (before.isNotEmpty()) { ImGui.textUnformatted(before); ImGui.sameLine(0f, 0f) }
                ImGui.textColored(1f, 0.8f, 0.3f, 1f, help.label.substring(range.first, range.last + 1))
                val after = help.label.substring(range.last + 1)
                if (after.isNotEmpty()) { ImGui.sameLine(0f, 0f); ImGui.textUnformatted(after) }
            }
            lines += help.label
            help.documentation?.takeIf { it.isNotBlank() }?.let {
                ImGui.pushTextWrapPos(ImGui.getFontSize() * 30f)
                ImGui.textUnformatted(it)
                ImGui.popTextWrapPos()
                lines += it
            }
            if (help.parameters.isNotEmpty()) {
                val index = help.activeParameter.coerceIn(0, help.parameters.size - 1)
                val position = strings.getString(PARAMETER_KEY, index + 1, help.parameters.size)
                ImGui.textDisabled(position)
                lines += position
            }
        }
        ImGui.end()
        lastShown = lines
    }

    companion object {
        const val WINDOW_ID = "##script_signature_help"
        const val PARAMETER_KEY = "lbl.script_editor.signature_help.parameter"
        private val FLAGS = ImGuiWindowFlags.NoTitleBar or ImGuiWindowFlags.AlwaysAutoResize or ImGuiWindowFlags.NoSavedSettings or
            ImGuiWindowFlags.NoFocusOnAppearing or ImGuiWindowFlags.NoNav or ImGuiWindowFlags.NoMove or ImGuiWindowFlags.NoInputs
    }
}
