package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.ui.actions.ActionContext
import com.pafoid.skate.editor.ui.actions.EditorAction
import com.pafoid.skate.editor.ui.actions.EditorActions
import com.pafoid.skate.editor.ui.actions.MenuTarget
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui

object MenuItems {
    @Suppress("LongParameterList") // the action and its menu target, plus three optional display overrides
    fun render(
        stringManager: StringManager,
        action: EditorAction,
        target: MenuTarget,
        tooltipKey: String = action.labelKey,
        tooltipOnly: Boolean = false,
        icon: String? = null,
    ) {
        val ctx = ActionContext(target)
        val label = (icon?.let { "$it " } ?: "") + stringManager.getString(action.labelKey)
        val clicked = ImGui.menuItem(label, action.shortcut?.display() ?: "", false, action.enabled(ctx))
        val fired = if (tooltipOnly) {
            stringManager.tippedWith(clicked, tooltipKey, action.shortcut)
        } else {
            stringManager.tipped(clicked, tooltipKey, action.shortcut)
        }
        if (fired) EditorActions.runIfEnabled(action.id, ctx)
    }
}
