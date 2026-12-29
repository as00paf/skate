package com.pafoid.skate.editor.project

import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.editor.operations.DiskChanges
import com.pafoid.skate.editor.operations.OpFailure
import java.io.File
import java.util.concurrent.TimeUnit

class DiskWatch(
    private val disk: DiskChanges,
    private val executor: StepExecutor,
    private val busy: () -> Boolean,
    private val clockMs: () -> Long = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) },
) {
    private data class Stamp(val modified: Long, val length: Long)

    private class Look(val file: File, val stamp: Stamp, val changed: Boolean)

    private val seen = HashMap<File, Stamp>()
    private var looking = false
    private var nextLook = 0L

    private val mustWait get() = busy() || disk.isWriting

    fun update() {
        if (looking || clockMs() < nextLook || mustWait) return
        nextLook = clockMs() + INTERVAL_MS
        val documents = disk.documents
        seen.keys.retainAll(documents.mapTo(HashSet()) { it.file })
        val known = HashMap(seen)
        looking = true
        executor.background {
            val looks = documents.mapNotNull { look(it, known[it.file]) }
            executor.main {
                looking = false
                if (!mustWait) looks.forEach(::settle)
            }
        }
    }

    private fun look(document: DiskChanges.Document, known: Stamp?): Look? {
        val stamp = Stamp(document.file.lastModified(), document.file.length())
        if (stamp == known) return null
        return runCatching { Look(document.file, stamp, document.changedText() != null) }.getOrNull()
    }

    private fun settle(look: Look) {
        try {
            if (look.changed) disk.settle(look.file)
            seen[look.file] = look.stamp
        } catch (_: OpFailure) {
            seen.remove(look.file)
        }
    }

    private companion object {
        const val INTERVAL_MS = 1000L
    }
}
