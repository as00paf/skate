package com.pafoid.skate.editor.scripting

class ScriptConflict(val document: ScriptDocument, val keepMine: () -> Unit, val loadTheirs: () -> Unit)

class ScriptConflicts(private val onSettled: () -> Unit = {}) {
    private val waiting = LinkedHashMap<ScriptDocument, ScriptConflict>()

    val current: ScriptConflict? get() = waiting.values.firstOrNull()

    fun ask(conflict: ScriptConflict) {
        waiting[conflict.document] = conflict
    }

    fun keepMine() = answer { it.keepMine() }

    fun loadTheirs() = answer { it.loadTheirs() }

    fun cancel() = answer {}

    private fun answer(action: (ScriptConflict) -> Unit) {
        val conflict = current ?: return
        waiting.remove(conflict.document)
        action(conflict)
        if (waiting.isEmpty()) onSettled()
    }
}
