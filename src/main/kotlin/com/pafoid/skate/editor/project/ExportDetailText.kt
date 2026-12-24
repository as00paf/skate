package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.utils.ExportDetail
import com.pafoid.skate.engine.utils.ExportNotice
import java.util.Properties

object ExportDetailText {
    private const val RESOURCE = "/editor/strings/assets.properties"

    private val english: Properties by lazy {
        Properties().apply {
            ExportDetailText::class.java.getResourceAsStream(RESOURCE)?.use { load(it.reader(Charsets.UTF_8)) }
        }
    }

    fun english(detail: ExportDetail, args: List<String> = emptyList()): String? = english(detail.key, args)

    fun english(notice: ExportNotice): String =
        english(notice.warning.key, notice.args) ?: listOf(notice.warning.name).plus(notice.args).joinToString(" ")

    private fun english(key: String, args: List<String>): String? = english.getProperty(key)?.let { text ->
        if (args.isEmpty()) text else runCatching { String.format(text, *args.toTypedArray()) }.getOrDefault(text)
    }
}
