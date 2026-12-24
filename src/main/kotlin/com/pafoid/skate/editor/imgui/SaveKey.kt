package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.data.EditorFocus
import com.pafoid.skate.editor.data.EditorShortcuts
import imgui.ImGui
import imgui.flag.ImGuiFocusedFlags
import imgui.flag.ImGuiKey

object SaveKey {
    fun pressedInWindow(): Boolean {
        if (!ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows)) return false
        EditorFocus.claim(EditorShortcuts.SAVE_SCENE.combo(), EditorShortcuts.SAVE_SCENE_AS.combo())
        return ImGui.getIO().keyCtrl && ImGui.isKeyPressed(ImGuiKey.S, false)
    }
}
