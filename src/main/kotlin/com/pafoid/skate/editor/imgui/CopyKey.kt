package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.data.EditorFocus
import com.pafoid.skate.editor.data.EditorShortcuts
import imgui.ImGui
import imgui.flag.ImGuiFocusedFlags
import imgui.flag.ImGuiKey

object CopyKey {
    fun pressedInWindow(): Boolean {
        if (!ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows)) return false
        EditorFocus.claim(EditorShortcuts.COPY.combo())
        val io = ImGui.getIO()
        return io.keyCtrl && !io.wantTextInput && WindowKeys.pressed(ImGuiKey.C, false)
    }
}
