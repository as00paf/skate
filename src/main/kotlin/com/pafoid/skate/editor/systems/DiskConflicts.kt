package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.operations.DiskConflict
import java.io.File

class DiskConflicts(private val onSettled: () -> Unit = {}) {
    private val waiting = LinkedHashMap<File, DiskConflict>()

    val current: DiskConflict? get() = waiting.values.firstOrNull()

    fun ask(conflict: DiskConflict) {
        waiting[conflict.file] = conflict
    }

    fun keepMine() = answer { it.keepMine() }

    fun loadTheirs() = answer { it.loadTheirs() }

    fun cancel() = answer {}

    private fun answer(action: (DiskConflict) -> Unit) {
        val conflict = current ?: return
        waiting.remove(conflict.file)
        action(conflict)
        if (waiting.isEmpty()) onSettled()
    }
}
