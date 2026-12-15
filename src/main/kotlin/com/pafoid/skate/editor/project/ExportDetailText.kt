package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.utils.ExportDetail
import java.util.Properties

/**
 * The English text of an [ExportDetail] for the CLI and MCP, which have no editor [com.pafoid.skate.engine.core.StringManager]:
 * read once from the bundled `editor/strings/assets.properties`. Null when the key or the file is missing.
 */
object ExportDetailText {
    private const val RESOURCE = "/editor/strings/assets.properties"

    private val english: Properties by lazy {
        Properties().apply {
            ExportDetailText::class.java.getResourceAsStream(RESOURCE)?.use { load(it.reader(Charsets.UTF_8)) }
        }
    }

    fun english(detail: ExportDetail, args: List<String> = emptyList()): String? {
        val text = english.getProperty(detail.key) ?: return null
        if (args.isEmpty()) return text
        return runCatching { String.format(text, *args.toTypedArray()) }.getOrDefault(text)
    }
}
