package com.pafoid.skate.editor.scripting.code

import com.pafoid.skate.engine.scripting.host.ScriptError
import java.io.File

data class CodeState(
    val status: Status,
    val errors: List<ScriptError> = emptyList(),
    val entry: String? = null,
) {
    enum class Status {
        NONE,
        COMPILING,
        READY,

        FAILED,
    }

    companion object {
        val NONE = CodeState(Status.NONE)
    }
}

data class CodeErrorRow(val location: String, val message: String, val file: File?, val line: Int?) {
    val text: String get() = "$location  $message"

    companion object {
        fun of(errors: List<ScriptError>): List<CodeErrorRow> = errors.map { e ->
            val file = File(e.path).takeIf { it.extension == CodeTemplates.EXTENSION }
            CodeErrorRow(CodeModuleService.location(e), e.message.lineSequence().first(), file, e.line)
        }
    }
}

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
