package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.project.RecentProjectDisplayInfo
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.project.Project
import imgui.ImGui
import java.io.File

/**
 * The menu under the project name in the menu bar (it replaces the Switch Project window): the recent projects, newest
 * first, each with its folder; picking one opens it. Projects whose file no longer exists are not listed.
 */
class RecentProjectsMenu(
    private val strings: StringManager,
    private val events: EventSystem,
    private val recentPaths: () -> List<String>,
    private val currentPath: () -> String?,
    private val read: (File) -> Project?,
) {
    data class Entry(val name: String, val path: String, val exists: Boolean, val current: Boolean, val lastOpened: Long?) {
        val opens: Boolean get() = exists && !current
    }

    /** Read when the menu opens, not every frame: each entry reads its project file. */
    private var snapshot: List<Entry> = emptyList()

    /** Call on the button's click, then [render] inside the popup. */
    fun refresh() {
        snapshot = entries(recentPaths(), currentPath(), read)
    }

    fun render() {
        ImGui.textDisabled(strings.getString("lbl.recent_projects.title"))
        if (snapshot.isEmpty()) ImGui.textDisabled(strings.getString("lbl.no_recent_projects"))
        snapshot.forEachIndexed { i, entry ->
            if (ImGui.menuItem("${entry.name}##recent_$i", shortPath(entry.path), entry.current, entry.exists && !entry.current)) {
                pick(entry)
            }
            Tooltips.always(tooltip(entry))
        }
        ImGui.separator()
        if (strings.tipped(ImGui.menuItem(strings.getString("menu.file.open_project_menu") + "..."), "menu.file.open_project_menu")) {
            events.publish(ProjectEvent.OpenProjectFileRequested)
        }
        if (strings.tipped(ImGui.menuItem(strings.getString("menu.file.new_project") + "..."), "menu.file.new_project")) {
            events.publish(WindowAction.Show("window.project_wizard"))
        }
    }

    fun pick(entry: Entry): Boolean {
        if (!entry.opens) return false
        events.publish(WindowAction.Hide("window.project_wizard"))
        events.publish(ProjectEvent.OpenProjectRequested(entry.path))
        return true
    }

    private fun tooltip(entry: Entry): String = when {
        !entry.exists -> strings.getString("lbl.recent_projects.not_found", entry.path)
        entry.current -> strings.getString("lbl.recent_projects.current", entry.path)
        else -> {
            val last = entry.lastOpened?.let { RecentProjectDisplayInfo(entry.name, entry.path, it, true).getLastOpenedString(strings) }
            if (last == null) entry.path else strings.getString("lbl.recent_projects.tooltip", entry.path, last)
        }
    }

    companion object {
        const val POPUP = "##recent_projects_menu"
        const val MAX_PATH_CHARS = 48

        fun entries(paths: List<String>, currentPath: String?, read: (File) -> Project?): List<Entry> {
            val current = currentPath?.let { File(it).absoluteFile }
            // A missing file (project folder or .skateproject deleted or moved) is skipped; an unreadable one is greyed.
            return paths.map { File(it).absoluteFile }.distinct().filter { it.isFile }.map { file ->
                val project = read(file)
                Entry(
                    name = project?.name?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension,
                    path = file.path,
                    exists = project != null,
                    current = file == current,
                    lastOpened = project?.lastOpenedDate,
                )
            }
        }

        fun shortPath(projectFile: String, max: Int = MAX_PATH_CHARS): String {
            val folder = File(projectFile).parent ?: projectFile
            if (folder.length <= max) return folder
            val keep = max - 3
            return folder.take(keep / 2) + "..." + folder.takeLast(keep - keep / 2)
        }
    }
}
