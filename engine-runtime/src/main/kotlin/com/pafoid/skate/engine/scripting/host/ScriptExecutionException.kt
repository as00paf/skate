package com.pafoid.skate.engine.scripting.host

import java.io.File

/** A script failed at run time in [file] (at [line] when known); the stack trace points at the script, not the host. */
class ScriptExecutionException(message: String, val file: String, val line: Int?) : RuntimeException(message) {
    init {
        stackTrace = arrayOf(StackTraceElement("script", "run", File(file).name, line ?: -1))
    }
}
