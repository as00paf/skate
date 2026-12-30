package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.automation.UiKeyTrace
import imgui.ImGui

object WindowKeys {
    fun pressed(key: Int, repeat: Boolean = true): Boolean =
        ImGui.isKeyPressed(key, repeat).also { if (it) UiKeyTrace.shortcutFired() }
}
