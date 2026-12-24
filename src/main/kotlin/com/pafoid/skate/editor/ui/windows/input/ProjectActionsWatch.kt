package com.pafoid.skate.editor.ui.windows.input

import java.io.File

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
