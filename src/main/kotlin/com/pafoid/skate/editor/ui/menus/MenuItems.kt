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
        val clicked = ImGui.menuItem(stringManager.getString(entry.labelKey))
        val fired = if (tooltipOnly) {
            stringManager.tippedWith(clicked, entry.tooltipKey)
        } else {
            stringManager.tipped(clicked, entry.tooltipKey)
        }
        if (fired) entry.event(target)?.let(eventSystem::publish)
    }
}
