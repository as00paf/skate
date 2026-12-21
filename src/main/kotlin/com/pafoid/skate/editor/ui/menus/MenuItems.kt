package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui

object MenuItems {
    fun render(
        stringManager: StringManager,
        eventSystem: EventSystem,
        entry: MenuEntry,
        target: MenuTarget,
        tooltipOnly: Boolean = false,
    ) {
        val label = stringManager.getString(entry.labelKey)
        val fired = if (tooltipOnly) {
            stringManager.tippedWith(ImGui.menuItem(label), entry.tooltipKey)
        } else {
            stringManager.tipped(ImGui.menuItem(label), entry.tooltipKey)
        }
        if (fired) entry.event(target)?.let(eventSystem::publish)
    }
}
