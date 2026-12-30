package com.pafoid.skate.editor.project

import java.io.StringReader
import java.util.Properties

internal object PropertiesText {
    fun withEntry(source: String, key: String, value: String?): String {
        val entries = logicalLines(source).toMutableList()
        val matches = entries.indices.filter { keyOf(entries[it]) == key }
        val entry = value?.let { "${escapeKey(key)}=${escapeValue(it)}" }
        when {
            entry == null -> matches.asReversed().forEach(entries::removeAt)
            matches.isNotEmpty() -> entries[matches.last()] = entry
            entries.lastOrNull()?.isEmpty() == true -> entries.add(entries.lastIndex, entry)
            else -> entries += listOf(entry, "")
        }
        return entries.joinToString("\n").replace("\n", if ("\r\n" in source) "\r\n" else "\n")
    }

    fun read(source: String): Map<String, String> {
        val table = Properties().apply { load(StringReader(source)) }
        return table.stringPropertyNames().associateWith(table::getProperty)
    }

    private fun logicalLines(source: String): List<String> {
        if (source.isEmpty()) return emptyList()
        val logical = mutableListOf<String>()
        var continued = false
        for (line in source.lines()) {
            if (continued) logical[logical.lastIndex] += "\n$line" else logical += line
            val comment = !continued && line.trimStart().firstOrNull() in COMMENT_MARKS
            continued = !comment && line.takeLastWhile { it == '\\' }.length % 2 == 1
        }
        return logical
    }

    private fun keyOf(entry: String): String? = read(entry).keys.firstOrNull()

    private fun escapeKey(key: String) = escape(key).replace(Regex("[ :=#!]")) { "\\${it.value}" }

    private fun escapeValue(value: String) = escape(value).let { if (it.startsWith(" ")) "\\$it" else it }

    private fun escape(text: String) =
        text.replace("\\", "\\\\").replace("\r", "").replace("\n", "\\n").replace("\t", "\\t")

    private val COMMENT_MARKS = setOf('#', '!')
}
