package com.pafoid.skate.editor.ui.windows.project

import java.io.File

/**
 * Project window selection and "reveal this file" requests, as pure state the window consults while it draws its tree:
 * open the folders above the target, select it, scroll to it once, then stop.
 */
class ProjectReveal {
    var target: String? = null
        private set

    var selected: String? = null
        private set

    var wantsFocus = false
        private set

    fun request(path: String) {
        val normalized = normalizedPath(path)
        target = normalized
        selected = normalized
        wantsFocus = true
    }

    fun select(path: String) {
        selected = normalizedPath(path)
    }

    fun focusTaken() {
        wantsFocus = false
    }

    fun shouldOpen(folderPath: String): Boolean = target?.let { isAncestor(folderPath, it) } == true

    fun isTarget(path: String): Boolean = target != null && target == normalizedPath(path)

    fun isSelected(path: String): Boolean = selected != null && selected == normalizedPath(path)

    fun filterHidesTarget(filter: String): Boolean {
        val t = target ?: return false
        return filter.isNotBlank() && !File(t).name.contains(filter.trim(), ignoreCase = true)
    }

    fun done() {
        target = null
    }
}

private fun normalizedPath(path: String): String = File(path).absoluteFile.toPath().normalize().toString()

private fun isAncestor(folder: String, file: String): Boolean {
    val f = File(normalizedPath(folder)).toPath()
    val p = File(normalizedPath(file)).toPath()
    return p != f && p.startsWith(f)
}
