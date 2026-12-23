package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.ui.actions.EditorActions
import com.pafoid.skate.editor.ui.actions.MenuTarget
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import imgui.ImGui

object UiCreateMenu {
    fun render(stringManager: StringManager, parent: GameObject?) {
        val open = ImGui.beginMenu(stringManager.label("context.create_ui", "${Icons.WINDOW_MAXIMIZE} "))
        UiProbe.item("context.create_ui", stringManager.getString("context.create_ui"))
        if (!open) return
        val target = MenuTarget(null, parent)
        EditorActions.group(EditorActions.GROUP_UI).forEach { MenuItems.render(stringManager, it, target) }
        ImGui.endMenu()
    }
}
