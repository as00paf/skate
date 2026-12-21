package com.pafoid.skate.editor.ui.windows.settings

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.ImVec2
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiSelectableFlags
import imgui.internal.ImGui.beginChild
import imgui.internal.ImGui.endChild
import imgui.internal.ImGui.sameLine
import imgui.type.ImString

class SettingsCategory(val id: String, val labelKey: String, val searchTerms: List<String>, val render: () -> Unit)

/**
 * The layout shared by Project Settings and Editor Settings: a search box over the category list on the left, the
 * selected category on the right, both ending [footerHeight] above the bottom.
 */
class SettingsCategoryPanes(
    private val strings: StringManager,
    initialId: String = "general",
    private val categories: () -> List<SettingsCategory>,
) {
    private val searchBuffer = ImString("", 128)
    private var selectedId = initialId

    fun render(footerHeight: Float) {
        val avail = ImVec2()
        ImGui.getContentRegionAvail(avail)
        val leftW = avail.x * 0.3f
        val rightW = (avail.x - leftW) - ImGui.getStyle().itemSpacingX
        val contentH = avail.y - footerHeight
        val all = categories()

        beginChild("leftPane", leftW, contentH)
        ImGui.pushItemWidth(-1f)
        val hint = "${Icons.SEARCH} ${strings.getString("settings.search.placeholder")}"
        ImGui.inputTextWithHint("##settings_search", hint, searchBuffer)
        ImGui.popItemWidth()
        ImGui.spacing()
        val query = searchBuffer.get().lowercase()
        for (cat in all.filter { matchesSearch(query, it.searchTerms) }) {
            val isSelected = cat.id == selectedId
            if (isSelected) ImGui.pushStyleColor(ImGuiCol.Header, 0.25f, 0.45f, 0.75f, 1f)
            val label = strings.getString(cat.labelKey)
            val clicked = ImGui.selectable(label, isSelected, ImGuiSelectableFlags.SpanAllColumns)
            UiProbe.item(cat.labelKey, label)
            if (clicked) selectedId = cat.id
            if (isSelected) ImGui.popStyleColor()
        }
        endChild()
        sameLine()

        beginChild("rightPane", rightW, contentH)
        all.find { it.id == selectedId }?.let { cat ->
            UiProbe.scope(cat.labelKey, strings.getString(cat.labelKey)) { cat.render() }
        }
        endChild()
    }
}

fun matchesSearch(query: String, terms: List<String>): Boolean =
    query.isBlank() || terms.any { it.contains(query, ignoreCase = true) }
