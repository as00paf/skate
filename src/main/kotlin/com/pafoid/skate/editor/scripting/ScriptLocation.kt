package com.pafoid.skate.editor.scripting

import java.io.File

data class ScriptLocation(val file: File, val line: Int?) {
    companion object {
        private val ERROR = Regex("""^((?:[A-Za-z]:)?[^:\n]+\.\w+)(?::(\d+)(?::\d+)?)?: """)

        fun of(logMessage: String): ScriptLocation? {
            val (path, line) = ERROR.find(logMessage)?.destructured ?: return null
            val file = File(path)
            return if (ScriptLanguage.of(file).host == null) null else ScriptLocation(file, line.toIntOrNull())
        }
    }
}
