package com.pafoid.skate.editor.scripting

import com.pafoid.skate.engine.scripting.host.ScriptError
import java.io.File

enum class DiagnosticSource { COMPILE, RUNTIME }

enum class DiskSync { UNCHANGED, RELOADED, CONFLICT }

data class ScriptDiagnostic(val line: Int?, val column: Int?, val message: String, val source: DiagnosticSource) {
    companion object {
        fun from(error: ScriptError, source: DiagnosticSource) =
            ScriptDiagnostic(error.line, error.column, error.message, source)
    }
}

class ScriptDocument(val file: File, text: String) {
    var text: String = text
        private set
    private var savedText: String = text

    var isConflicting = false
        private set

    var diagnostics: List<ScriptDiagnostic> = emptyList()
        private set

    val name: String get() = file.name
    val language: ScriptLanguage get() = ScriptLanguage.of(file)

    val isCompiled: Boolean get() = language.host != null

    val isModuleSource: Boolean get() = file.extension.equals("kt", ignoreCase = true)
    val isDirty: Boolean get() = text != savedText

    fun edit(newText: String) {
        text = newText
    }

    fun markSaved() {
        savedText = text
        isConflicting = false
    }

    fun syncWith(disk: String): DiskSync = when {
        disk == savedText -> DiskSync.UNCHANGED.also { isConflicting = false }
        disk == text -> DiskSync.UNCHANGED.also { markSaved() }
        isDirty -> DiskSync.CONFLICT.also { isConflicting = true }
        else -> DiskSync.RELOADED.also { replaceWith(disk) }
    }

    fun replaceWith(disk: String) {
        text = disk
        markSaved()
    }

    fun setDiagnostics(source: DiagnosticSource, errors: List<ScriptDiagnostic>) {
        diagnostics = (diagnostics.filter { it.source != source } + errors)
            .sortedBy { it.source }
            .distinctBy { Triple(it.line, it.column, it.message) }
    }

    fun clearDiagnostics(source: DiagnosticSource) = setDiagnostics(source, emptyList())

    val lineCount: Int get() = text.count { it == '\n' } + 1

    fun diagnosticsAt(line: Int): List<ScriptDiagnostic> = diagnostics.filter { it.line == line }

    fun offsetOfLine(line: Int): Int {
        var offset = 0
        var current = 1
        while (current < line) {
            val next = text.indexOf('\n', offset)
            if (next < 0) return text.length
            offset = next + 1
            current++
        }
        return offset
    }

    fun lineOfOffset(offset: Int): Int =
        text.substring(0, offset.coerceIn(0, text.length)).count { it == '\n' } + 1

    fun matchesPath(errorPath: String): Boolean {
        val a = file.path.replace('\\', '/')
        val b = errorPath.replace('\\', '/')
        return a == b || a.endsWith("/" + b.removePrefix("./"))
    }

    companion object {
        fun resolve(path: String, projectDir: File?): File {
            val direct = File(path)
            if (direct.isAbsolute || projectDir == null) return direct
            val inProject = File(projectDir, path)
            return if (inProject.exists() || !direct.exists()) inProject else direct
        }

        fun load(file: File): ScriptDocument = ScriptDocument(file, file.readText())
    }
}
