package com.pafoid.skate.editor.imgui

import java.io.File

/**
 * Persists the editor layout: the ImGui ini (dock nodes, window geometry, viewports)
 * and a sidecar file listing which windows were open.
 */
class EditorLayoutStore(
    val iniFile: File,
    private val openWindowsFile: File,
    private val toolBarsFile: File? = null,
) {
    fun hasSavedDockLayout(): Boolean =
        iniFile.isFile && iniFile.length() > 0 && isCurrentFormat(runCatching { iniFile.readText() }.getOrDefault(""))

    fun saveOpenWindows(names: Collection<String>) {
        runCatching { openWindowsFile.writeText(names.joinToString("\n")) }
    }

    fun loadOpenWindows(): Set<String>? {
        if (!openWindowsFile.isFile) return null
        val lines = runCatching { openWindowsFile.readLines() }.getOrNull() ?: return null
        return lines.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    /** Drops stale `DockId` entries of dialogs from the ini (older layouts docked them), keeping size and position. */
    fun removeDockIds(windowIds: Collection<String>) {
        if (!iniFile.isFile) return
        val text = runCatching { iniFile.readText() }.getOrNull() ?: return
        val cleaned = stripDockIds(text, windowIds)
        if (cleaned != text) runCatching { iniFile.writeText(cleaned) }
    }

    fun saveToolBars(text: String) {
        toolBarsFile?.let { runCatching { it.writeText(text) } }
    }

    fun loadToolBars(): String? = toolBarsFile?.takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }

    fun clear() {
        iniFile.delete()
        openWindowsFile.delete()
        toolBarsFile?.delete()
    }

    companion object {
        fun stripDockIds(ini: String, windowIds: Collection<String>): String {
            val suffixes = windowIds.map { "${ImGuiIds.STABLE}$it]" }
            var inDialog = false
            val out = ArrayList<String>()
            for (line in ini.split("\n")) {
                val trimmed = line.trimEnd('\r')
                if (trimmed.startsWith("[")) inDialog = trimmed.startsWith("[Window][") && suffixes.any { trimmed.endsWith(it) }
                if (inDialog && trimmed.startsWith("DockId=")) continue
                out.add(line)
            }
            return out.joinToString("\n")
        }

        fun isCurrentFormat(ini: String): Boolean = ini.contains("[Window][") && ini.contains("${ImGuiIds.STABLE}window.")

        /** Windows that belong to the no-project state and are never restored once a project is open. */
        val NOT_RESTORED_WITH_PROJECT = setOf("window.project_wizard")

        /**
         * The saved windows to reopen once a project is open, or null when there is no saved list or none of them is
         * a window the editor can restore (a layout saved on the project wizard alone, names of removed windows): the
         * caller then shows the default windows instead of a blank editor.
         */
        fun windowsToRestore(saved: Set<String>?, restorable: Collection<String>): Set<String>? {
            if (saved == null) return null
            val known = restorable.toSet() - NOT_RESTORED_WITH_PROJECT
            return saved.filterTo(LinkedHashSet()) { it in known }.ifEmpty { null }
        }

    }
}
