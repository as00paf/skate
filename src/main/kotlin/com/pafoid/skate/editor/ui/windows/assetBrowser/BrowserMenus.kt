package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiPopupFlags
import com.pafoid.skate.engine.render.shader.ShaderTemplates

enum class BrowserEmptyState {
    NONE,
    NOTHING_YET,
    NO_RESULTS;

    companion object {
        fun of(total: Int, shown: Int): BrowserEmptyState = when {
            shown > 0 -> NONE
            total == 0 -> NOTHING_YET
            else -> NO_RESULTS
        }
    }
}

/**
 * An item of the right-click menu on the empty space of a browser list: create actions first, then the folder actions,
 * then copy.
 */
enum class EmptySpaceItem(val labelKey: String, val icon: String, val group: Group) {
    NEW_FOLDER("context.project.new_folder", Icons.FOLDER, Group.CREATE),
    NEW_FILE("context.project.new_file", Icons.PLUS, Group.CREATE),
    NEW_SHADER("context.browser.new_shader", Icons.PLUS, Group.CREATE),
    NEW_ITEM("context.browser.new_item", Icons.PLUS, Group.CREATE),
    NEW_DAMAGE_TYPES("context.browser.new_damage_types", Icons.PLUS, Group.CREATE),
    CITY_FROM_OSM("menu.file.import_city", Icons.CITY, Group.CREATE),
    REFRESH("context.browser.refresh", Icons.ARROW_ROTATE, Group.MAIN),
    SHOW_FOLDER("context.browser.show_folder", Icons.EXTERNAL_LINK, Group.MAIN),
    COPY_FOLDER_PATH("context.browser.copy_folder_path", Icons.COPY, Group.COPY);

    enum class Group { CREATE, MAIN, COPY }

    companion object {
        val PROJECT = listOf(NEW_FOLDER, NEW_FILE, REFRESH, SHOW_FOLDER, COPY_FOLDER_PATH)

        fun assetTab(hasFolder: Boolean, hasProject: Boolean = false, cityImport: Boolean = false, create: EmptySpaceItem? = null): List<EmptySpaceItem> = when {
            !hasFolder -> emptyList()
            hasProject && cityImport -> listOf(NEW_SHADER, CITY_FROM_OSM, REFRESH, SHOW_FOLDER, COPY_FOLDER_PATH)
            hasProject -> listOfNotNull(NEW_SHADER, create, REFRESH, SHOW_FOLDER, COPY_FOLDER_PATH)
            else -> listOf(REFRESH, SHOW_FOLDER, COPY_FOLDER_PATH)
        }

        fun separatorBefore(items: List<EmptySpaceItem>, index: Int): Boolean =
            index > 0 && items[index].group != items[index - 1].group
    }
}

object EmptySpaceMenu {
    /** [createExtra] draws more create entries (a submenu) after the last create item. */
    fun render(
        strings: StringManager,
        popupId: String,
        items: List<EmptySpaceItem>,
        createExtra: (() -> Unit)? = null,
        onPick: (EmptySpaceItem) -> Unit,
    ) {
        if (items.isEmpty()) return
        if (!ImGui.beginPopupContextWindow(popupId, ImGuiPopupFlags.MouseButtonRight or ImGuiPopupFlags.NoOpenOverItems)) return
        val lastCreate = items.indexOfLast { it.group == EmptySpaceItem.Group.CREATE }
        items.forEachIndexed { i, item ->
            if (EmptySpaceItem.separatorBefore(items, i)) ImGui.separator()
            if (strings.tipped(ImGui.menuItem("${item.icon} ${strings.getString(item.labelKey)}"), item.labelKey)) onPick(item)
            if (i == lastCreate) createExtra?.invoke()
        }
        ImGui.endPopup()
    }
}
