package com.pafoid.skate.editor.imgui

import imgui.internal.ImGuiDockNode
import imgui.internal.flag.ImGuiDockNodeFlags
import imgui.flag.ImGuiDockNodeFlags as PublicFlags

object DockLayoutFlags {
    const val CENTRAL_ADD = PublicFlags.AutoHideTabBar or ImGuiDockNodeFlags.NoWindowMenuButton

    const val CENTRAL_REMOVE = ImGuiDockNodeFlags.NoTabBar

    fun centralFlags(localFlags: Int): Int = (localFlags or CENTRAL_ADD) and CENTRAL_REMOVE.inv()

    fun applyCentral(node: ImGuiDockNode) {
        if (!node.isValidPtr) return
        val flags = centralFlags(node.localFlags)
        if (flags != node.localFlags) node.localFlags = flags
    }
}
