package com.pafoid.skate.editor.ui.windows.input

import java.io.File

/**
 * EDT-112 (INP-11 review): keeps Key Bindings in step with the project's actions file when something else changes it
 * (a text editor, a VCS pull, the CLI). Without it the window edits the set loaded when the project opened, and its
 * next edit writes that stale set over the outside change. [poll] runs while the window is open, checks at most every
 * [INTERVAL_MS], and calls [reload] when the window first looks at a file and whenever the file's time or size
 * changes; reloading after the window's own writes is harmless (the same set).
 */
internal class ProjectActionsWatch(
    private val file: () -> File?,
    private val reload: () -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var seenFile: File? = null
    private var seenStamp = 0L
    private var nextCheck = Long.MIN_VALUE

    fun poll() {
        val now = clock()
        if (now < nextCheck) return
        nextCheck = now + INTERVAL_MS
        val f = file() ?: run { seenFile = null; return }
        val stamp = if (f.isFile) f.lastModified() * 31 + f.length() else 0L
        if (f == seenFile && stamp == seenStamp) return
        seenFile = f
        seenStamp = stamp
        reload()
    }

    companion object {
        const val INTERVAL_MS = 1000L
    }
}
