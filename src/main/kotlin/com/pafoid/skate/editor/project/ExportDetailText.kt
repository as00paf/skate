package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.utils.ExportDetail
import com.pafoid.skate.engine.utils.ExportNotice
import java.util.Properties

/**
 * The English text of an [ExportDetail] or an [ExportNotice] for the CLI and MCP, which have no editor [com.pafoid.skate.engine.core.StringManager]:
 * read once from the bundled `editor/strings/assets.properties`. Null when the key or the file is missing.
 */
object ExportDetailText {
    private const val RESOURCE = "/editor/strings/assets.properties"

    private val english: Properties by lazy {
        Properties().apply {
            ExportDetailText::class.java.getResourceAsStream(RESOURCE)?.use { load(it.reader(Charsets.UTF_8)) }
        }
    }

    fun english(detail: ExportDetail, args: List<String> = emptyList()): String? = english(detail.key, args)

    /** The warning's message with its args filled in; its name and args when the string is missing. */
    fun english(notice: ExportNotice): String =
        english(notice.warning.key, notice.args) ?: listOf(notice.warning.name).plus(notice.args).joinToString(" ")

    private fun english(key: String, args: List<String>): String? = english.getProperty(key)?.let { text ->
        if (args.isEmpty()) text else runCatching { String.format(text, *args.toTypedArray()) }.getOrDefault(text)
    }
}
