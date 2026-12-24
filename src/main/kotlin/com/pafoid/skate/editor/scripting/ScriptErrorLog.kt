package com.pafoid.skate.editor.scripting

import com.pafoid.skate.engine.scripting.host.ScriptError

class ScriptErrorLog {
    private val errors = ArrayList<ScriptError>()

    fun add(error: ScriptError) {
        errors += error
    }

    fun reloaded(path: String, remaining: List<ScriptError>) {
        errors.removeIf { it.path == path }
        errors += remaining
    }

    fun dropFor(doc: ScriptDocument) {
        errors.removeIf { doc.matchesPath(it.path) }
    }

    fun clear() = errors.clear()

    fun showIn(doc: ScriptDocument) = doc.setDiagnostics(
        DiagnosticSource.RUNTIME,
        errors.filter { doc.matchesPath(it.path) }
            .map { ScriptDiagnostic.from(it, DiagnosticSource.RUNTIME) }
            .distinct(),
    )
}
