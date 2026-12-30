package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.data.EditorFocus
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.imgui.HamburgerMenuRenderer
import com.pafoid.skate.editor.imgui.MenuAction
import com.pafoid.skate.editor.imgui.WindowKeys
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.windows.input.KeyBindingsWindow
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui

class ToolsMenuBuilder(
    private val stringManager: StringManager,
) {
    fun render() = HamburgerMenuRenderer.menu(stringManager, HamburgerMenuModel.TOOLS, ::action)

    private fun action(id: String): MenuAction? = when (id) {
        "test_input" -> MenuAction { openTestInput() }
        "shell" -> MenuAction { EditorViews.windows.show(SHELL) }
        else -> null
    }

    fun handleShortcut() {
        val io = ImGui.getIO()
        val combo = EditorShortcuts.INPUT_TESTING.combo()
        if (EditorFocus.isClaimed(combo)) return
        val modifiersMatch = io.keyCtrl == combo.ctrl && io.keyShift == combo.shift
        if (modifiersMatch && WindowKeys.pressed(combo.key, false)) openTestInput()
    }

    private fun openTestInput() = EditorViews.windows.show(KeyBindingsWindow.TEST_TAB)
}

private const val SHELL = "window.shell"
