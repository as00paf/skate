package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import imgui.ImGui

object UiCreateMenu {
    fun render(stringManager: StringManager, eventSystem: EventSystem, parent: GameObject?) {
        if (!ImGui.beginMenu(stringManager.label("context.create_ui", "${Icons.WINDOW_MAXIMIZE} "))) return
        val target = MenuTarget(null, parent)
        MenuEntries.group(MenuEntries.GROUP_UI).forEach { MenuItems.render(stringManager, eventSystem, it, target) }
        ImGui.endMenu()
    }
}
