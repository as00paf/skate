package com.pafoid.skate.engine.assets.strings

import com.pafoid.skate.engine.core.StringSource
import java.io.File
import java.util.Properties

/**
 * A source is one table or a directory of per-area tables; translations sit next to each as
 * `<area>_<locale>.properties`, so area names must not end in `_xx`.
 */
object StringTables {
    private val LOCALIZED = Regex("^.+_[a-z]{2}$")

    fun baseTables(source: File): List<File> =
        if (source.isDirectory) {
            source.listFiles { f -> f.isFile && f.extension == "properties" && !isLocalized(f.nameWithoutExtension) }
                ?.sortedBy { it.name }.orEmpty()
        } else {
            listOf(source)
        }

    fun isLocalized(nameWithoutExtension: String): Boolean = LOCALIZED.matches(nameWithoutExtension)

    fun localizedName(tableName: String, locale: String): String {
        val dot = tableName.lastIndexOf('.')
        return if (dot < 0) "${tableName}_$locale" else "${tableName.substring(0, dot)}_$locale${tableName.substring(dot)}"
    }

    fun localized(table: File, locale: String): File = File(table.absoluteFile.parentFile, localizedName(table.name, locale))

    /** UTF-8, the encoding the tables are stored in. */
    fun read(file: File): Properties = Properties().apply { file.reader(Charsets.UTF_8).use { load(it) } }

    /** Translation files are per language. */
    fun languageOf(locale: String): String = locale.lowercase().substringBefore('_').substringBefore('-')

    class Layered(
        val table: Properties,
        val completeSources: Set<String>,
        val translated: Boolean,
        val duplicates: Map<String, List<String>>,
    )

    /** Shared by [StringManager] and [merged]. Later layers win, so missing translations fall back to the default language. */
    fun layer(
        sources: List<StringSource>,
        locale: String?,
        onError: (table: String, source: String, error: Exception) -> Unit = { _, _, _ -> },
    ): Layered {
        val table = Properties()
        val complete = HashSet<String>()
        val duplicates = LinkedHashMap<String, List<String>>()
        var translated = false
        val language = locale?.let(::languageOf)
        fun read(source: StringSource, name: String): Properties? = try {
            source.read(name)
        } catch (e: Exception) {
            onError(name, source.label, e)
            null
        }
        for (source in sources) {
            val names = source.baseTables()
            val defaults = names.mapNotNull { name -> read(source, name)?.let { name to it } }
            if (names.isNotEmpty() && defaults.size == names.size) complete += source.label
            defaults.flatMap { (name, t) -> t.stringPropertyNames().map { it to name } }
                .groupBy({ it.first }, { it.second }).filterValues { it.size > 1 }.forEach { (k, v) -> duplicates[k] = v }
            defaults.forEach { (_, t) -> table.putAll(t) }
            if (language != null) {
                names.mapNotNull { read(source, localizedName(it, language)) }.forEach {
                    table.putAll(it)
                    translated = true
                }
            }
        }
        return Layered(table, complete, translated, duplicates)
    }

    fun merged(source: File, locale: String? = null): Properties = layer(listOf(StringSource.files(source.path)), locale).table

    fun duplicateKeys(tables: List<File>): Map<String, List<String>> =
        tables.flatMap { file -> read(file).stringPropertyNames().map { it to file.name } }
            .groupBy({ it.first }, { it.second })
            .filterValues { it.size > 1 }
}
