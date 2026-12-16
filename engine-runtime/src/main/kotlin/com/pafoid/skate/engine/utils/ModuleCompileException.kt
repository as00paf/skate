package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.scripting.host.ScriptError

/** The project's `Code/` module does not compile, so the export stops: scenes depend on its types. [errors] are project-relative. */
class ModuleCompileException(val errors: List<ScriptError>) :
    IllegalStateException("Code/ does not compile:\n" + errors.joinToString("\n") { describe(it) }) {

    companion object {
        /** `Code/Game.kt:12:5: message`; the line and column only when known. */
        fun describe(error: ScriptError): String = buildString {
            append(error.path)
            error.line?.let { append(':').append(it) }
            if (error.line != null) error.column?.let { append(':').append(it) }
            append(": ").append(error.message)
        }
    }
}
