package com.pafoid.skate.editor.scripting.code

import com.pafoid.skate.engine.scripting.host.ScriptError
import java.io.File

/**
 * The project's game module as the editor shows it. [errors] are the errors of the last compile or load, plus the
 * errors module code raised since (a system or handler that threw).
 */
data class CodeState(
    val status: Status,
    val errors: List<ScriptError> = emptyList(),
    /** Binary name of the loaded module's entry point. */
    val entry: String? = null,
) {
    enum class Status {
        /** No project, or the project has no `Code/**/*.kt`. */
        NONE,
        COMPILING,
        READY,

        /** The last compile failed; the previous module (if any) keeps running. */
        FAILED,
    }

    companion object {
        val NONE = CodeState(Status.NONE)
    }
}

/** One row of the console's Code tab; a row with a [file] opens it in the script editor at [line] when clicked. */
data class CodeErrorRow(val location: String, val message: String, val file: File?, val line: Int?) {
    val text: String get() = "$location  $message"

    companion object {
        /** Rows for [errors]; [file] stays relative to the project (`Code/Spinner.kt`), as the script editor opens it. */
        fun of(errors: List<ScriptError>): List<CodeErrorRow> = errors.map { e ->
            val file = File(e.path).takeIf { it.extension == CodeTemplates.EXTENSION }
            CodeErrorRow(CodeModuleService.location(e), e.message.lineSequence().first(), file, e.line)
        }
    }
}

/** The status bar's view of a [CodeState]: a string key and its argument, or null when there is nothing to say. */
data class CodeStatusText(val key: String, val count: Int = 0, val error: Boolean = false) {
    companion object {
        const val COMPILING = "lbl.status_bar.code.compiling"

        fun of(state: CodeState): CodeStatusText? = when (state.status) {
            CodeState.Status.NONE -> null
            CodeState.Status.COMPILING -> CodeStatusText(COMPILING)
            CodeState.Status.FAILED -> CodeStatusText("lbl.status_bar.code.errors", state.errors.size, error = true)
            CodeState.Status.READY ->
                if (state.errors.isEmpty()) CodeStatusText("lbl.status_bar.code.ready")
                else CodeStatusText("lbl.status_bar.code.errors", state.errors.size, error = true)
        }
    }
}
