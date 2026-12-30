package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui

object EmptyState {

    class Action(val labelKey: String, val icon: String? = null, val onClick: () -> Unit)

    fun render(strings: StringManager, icon: String, messageKey: String, hintKey: String? = null, actions: List<Action> = emptyList()) =
        renderText(strings, "$icon  ${strings.getString(messageKey)}", hintKey?.let { strings.getString(it) }, actions)

    fun renderText(strings: StringManager, message: String, hint: String?, actions: List<Action> = emptyList()) {
        val lineHeight = ImGui.getTextLineHeightWithSpacing()
        val buttonsHeight = if (actions.isEmpty()) 0f else ImGui.getFrameHeightWithSpacing() + lineHeight * 0.5f
        val blockHeight = lineHeight * (if (hint != null) 2 else 1) + buttonsHeight
        val top = ImGui.getCursorPosY() + ((ImGui.getContentRegionAvailY() - blockHeight) / 2f).coerceAtLeast(0f)
        ImGui.setCursorPosY(top)

        centredDisabled(message)
        hint?.let { centredDisabled(it) }
        if (actions.isEmpty()) return

        ImGui.dummy(0f, lineHeight * 0.5f)
        val spacing = ImGui.getStyle().itemSpacingX
        val labels = actions.map { a -> strings.label(a.labelKey, a.icon?.let { "$it " } ?: "") }
        val widths = labels.map { ImGui.calcTextSize(it.substringBefore("###")).x + ImGui.getStyle().framePaddingX * 2 }
        val total = widths.sum() + spacing * (actions.size - 1)
        val oneLine = total <= ImGui.getContentRegionAvailX()
        if (oneLine) ImGui.setCursorPosX(ImGui.getCursorPosX() + ((ImGui.getContentRegionAvailX() - total) / 2f).coerceAtLeast(0f))
        actions.forEachIndexed { i, action ->
            if (i > 0 && oneLine) ImGui.sameLine()
            if (strings.tipped(MImGui.fitButton(labels[i]), action.labelKey)) action.onClick()
        }
    }

    fun noProject(strings: StringManager) = render(
        strings, Icons.FOLDER_OPEN, "empty.no_project", "empty.no_project.hint",
        listOf(
            Action("empty.no_project.new", Icons.PLUS) { EditorViews.windows.show("window.project_wizard") },
            Action("empty.no_project.open", Icons.FOLDER_OPEN) { EditorViews.project.openWithDialog() },
        ),
    )

    fun noScene(strings: StringManager, hintKey: String = "empty.no_scene.hint", actions: List<Action> = emptyList()) =
        render(strings, Icons.CUBE, "empty.no_scene", hintKey, actions)

    fun nothingSelected(strings: StringManager, messageKey: String) = render(strings, Icons.MOUSE_POINTER, messageKey)

    fun noResults(strings: StringManager, onClear: (() -> Unit)? = null) = render(
        strings, Icons.SEARCH, "empty.search", "empty.search.hint",
        onClear?.let { listOf(Action("empty.search.clear", Icons.WINDOW_CLOSE, it)) } ?: emptyList(),
    )

    fun nothingYet(strings: StringManager, icon: String, messageKey: String, hintKey: String? = null) =
        render(strings, icon, messageKey, hintKey)

    private fun centredDisabled(text: String) {
        val width = ImGui.calcTextSize(text).x
        if (width <= ImGui.getContentRegionAvailX()) {
            ImGui.setCursorPosX(ImGui.getCursorPosX() + ((ImGui.getContentRegionAvailX() - width) / 2f).coerceAtLeast(0f))
            ImGui.textDisabled(text)
            return
        }
        ImGui.pushTextWrapPos(0f)
        ImGui.textDisabled(text)
        ImGui.popTextWrapPos()
    }
}
