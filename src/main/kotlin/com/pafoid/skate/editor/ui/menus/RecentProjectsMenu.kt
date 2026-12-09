package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.editor.project.RecentProjectDisplayInfo
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import java.io.File

/**
 * EDT-132: the menu under the project name in the menu bar (it replaces the Switch Project window): the recent
 * projects, newest first, each with its folder; picking one opens it. The open project is ticked, a moved or deleted
 * one greyed out. Then Open Project... and New Project.... Names and paths are data, not translated labels.
 */
class RecentProjectsMenu(
    private val strings: StringManager,
    private val events: EventSystem,
    /** The recent `.skateproject` paths, newest first (`EditorSettings.recentProjects`). */
    private val recentPaths: () -> List<String>,
    private val currentPath: () -> String?,
    private val read: (File) -> Project?,
) {
    data class Entry(val name: String, val path: String, val exists: Boolean, val current: Boolean, val lastOpened: Long?) {
        /** What picking it does: open it, or nothing (the open project, or a missing one). */
        val opens: Boolean get() = exists && !current
    }

    /** Read when the menu opens, not every frame: each entry reads its project file. */
    private var snapshot: List<Entry> = emptyList()

    /** Call on the button's click, then [render] inside the popup. */
    fun refresh() {
        snapshot = entries(recentPaths(), currentPath(), read)
    }

    /** The menu's items: recent projects, then Open and New. */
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

    /** Opens [entry] when it can be opened; true when it did. */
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

        /**
         * The menu's entries for [paths] (newest first, duplicates dropped). Names come from the project files; a file
         * that is gone or unreadable keeps its file name and is marked missing.
         */
        fun entries(paths: List<String>, currentPath: String?, read: (File) -> Project?): List<Entry> {
            val current = currentPath?.let { File(it).absoluteFile }
            return paths.map { File(it).absoluteFile }.distinct().map { file ->
                val project = if (file.isFile) read(file) else null
                Entry(
                    name = project?.name?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension,
                    path = file.path,
                    exists = project != null,
                    current = file == current,
                    lastOpened = project?.lastOpenedDate,
                )
            }
        }

        /** The project's folder, shortened in the middle to [MAX_PATH_CHARS] so the menu stays narrow. */
        fun shortPath(projectFile: String, max: Int = MAX_PATH_CHARS): String {
            val folder = File(projectFile).parent ?: projectFile
            if (folder.length <= max) return folder
            val keep = max - 3
            return folder.take(keep / 2) + "..." + folder.takeLast(keep - keep / 2)
        }
    }
}
