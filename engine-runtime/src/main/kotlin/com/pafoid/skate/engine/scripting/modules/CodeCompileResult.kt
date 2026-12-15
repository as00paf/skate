package com.pafoid.skate.engine.scripting.modules

import com.pafoid.skate.engine.scripting.host.ScriptError
import java.io.File

sealed interface CodeCompileResult {
    /** The project has no `Code/**/*.kt`, so it has no module. */
    data object NoCode : CodeCompileResult

    /** [entry]: binary name of the module's `GameModule` class; [cached]: [jar] was read back, not compiled. */
    data class Success(
        val jar: File,
        val key: String,
        val entry: String,
        val cached: Boolean,
        val millis: Long,
        val warnings: List<ScriptError> = emptyList(),
    ) : CodeCompileResult

    data class Failure(val errors: List<ScriptError>, val millis: Long) : CodeCompileResult
}
