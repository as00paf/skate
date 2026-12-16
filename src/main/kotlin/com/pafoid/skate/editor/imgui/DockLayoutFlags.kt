package com.pafoid.skate.editor.imgui

import imgui.internal.ImGuiDockNode
import imgui.internal.flag.ImGuiDockNodeFlags
import imgui.flag.ImGuiDockNodeFlags as PublicFlags

object DockLayoutFlags {
    /** Hides the tab bar while the node holds one window; no window-list button. */
    const val CENTRAL_ADD = PublicFlags.AutoHideTabBar or ImGuiDockNodeFlags.NoWindowMenuButton

    /** Older saved layouts gave the node NoTabBar, which also stops windows from being tabbed into it. */
    const val CENTRAL_REMOVE = ImGuiDockNodeFlags.NoTabBar

    fun centralFlags(localFlags: Int): Int = (localFlags or CENTRAL_ADD) and CENTRAL_REMOVE.inv()

    fun applyCentral(node: ImGuiDockNode) {
        if (!node.isValidPtr) return
        val flags = centralFlags(node.localFlags)
        if (flags != node.localFlags) node.localFlags = flags
    }
}
