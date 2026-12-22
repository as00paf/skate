package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import java.util.IllegalFormatException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference

/**
 * Sources are layered in the order they were added ([loadStrings] first, then each [addStrings]): for every source its
 * default tables, then its translation for the current locale. Later layers win, so a key missing from a translation
 * shows the default-language text. See `docs/design/string-loading.md`.
 *
 * Reloads ([loadStrings], [addStrings], [setLocale]) may run on any thread and are serialized; each builds a complete
 * new table and publishes it with one atomic swap. Lookups read the published snapshot without locking, so a reader
 * sees either the old table or the new one, never a mix.
 */
class StringManager(
    private val logger: LoggerService,
    initialLocale: String = "en",
    private val logSource: String = "editor",
) {
    /**
     * Writers build a new one off to the side and swap it in with [current]; readers take one volatile read and never
     * lock.
     */
    private class Snapshot(val locale: String, val table: Map<String, String>, val revision: Int) {
        /** Placeholders handed out for missing keys; the first miss of a key is logged, later ones reuse the string. */
        val missing = ConcurrentHashMap<String, String>()
        val badFormats: MutableSet<String> = ConcurrentHashMap.newKeySet()
    }

    private val current = AtomicReference(Snapshot(initialLocale, emptyMap(), revision = 0))

    private var targetLocale = initialLocale
    private var base: StringSource? = null
    private val extras = mutableListOf<StringSource>()
    private val sources: List<StringSource> get() = listOfNotNull(base) + extras

    val locale: String get() = current.get().locale

    /** Changes whenever a lookup may give another text: a new locale, or tables loaded, added or removed. */
    val revision: Int get() = current.get().revision

    /**
     * Reads files on the calling thread (the editor calls it from the IO thread); lookups meanwhile keep the old table.
     */
    @Synchronized
    fun loadStrings(path: String): Boolean {
        val source = StringSource.files(path)
        extras.removeAll { it.label == source.label }
        base = source
        return rebuild(source)
    }

    fun addStrings(path: String): Boolean = addStrings(StringSource.files(path))

    /** A source with the same label replaces the earlier one in place. */
    @Synchronized
    fun addStrings(source: StringSource): Boolean {
        val index = extras.indexOfFirst { it.label == source.label }
        if (index >= 0) extras[index] = source else extras.add(source)
        return rebuild(source)
    }

    /** Removes the [addStrings] source labelled [label]; returns whether there was one. */
    @Synchronized
    fun removeStrings(label: String): Boolean {
        if (!extras.removeAll { it.label == label }) return false
        publish(layer())
        return true
    }

    /** Regional forms such as `fr-CA` or `fr_CA` use the `fr` tables. */
    @Synchronized
    fun setLocale(locale: String): Boolean {
        if (targetLocale == locale) return false
        targetLocale = locale
        return publish(layer()).translated
    }

    /** Caller holds the monitor. */
    private fun rebuild(added: StringSource): Boolean {
        val result = publish(layer())
        if (added.baseTables().isEmpty()) logger.log("No string tables found at ${added.label}", LogLevel.ERROR, source = logSource)
        return added.label in result.completeSources
    }

    private fun publish(result: StringTables.Layered): StringTables.Layered {
        val table = HashMap<String, String>(result.table.size * 2)
        result.table.stringPropertyNames().forEach { table[it] = result.table.getProperty(it) }
        current.set(Snapshot(targetLocale, table, current.get().revision + 1))
        return result
    }

    private fun layer(): StringTables.Layered = StringTables.layer(sources, targetLocale) { table, label, e ->
        logger.log("Failed to load strings table $table from $label (locale $targetLocale)", LogLevel.ERROR, source = logSource, throwable = e)
    }.also { result ->
        result.duplicates.forEach { (key, tables) ->
            if (isGameOverride(tables)) return@forEach
            logger.log("String key $key is defined in several tables: $tables", LogLevel.WARN, source = logSource)
        }
    }

    /**
     * An exported game packs its own `strings.properties` with the engine's tables in one source: a game key there
     * overriding one engine table is the documented way to change engine text, not a duplicate.
     */
    private fun isGameOverride(tables: List<String>): Boolean =
        ProjectLayout.STRINGS_FILE in tables && tables.count { it != ProjectLayout.STRINGS_FILE } <= 1

    fun hasString(key: String): Boolean = current.get().table.containsKey(key)

    /** Lock-free and allocation-free for a defined key (and for a missing key after its first miss). */
    fun getString(key: String): String = lookup(current.get(), key)

    fun getString(key: String, vararg formatArgs: Any): String {
        val snap = current.get()
        return format(snap, key, lookup(snap, key), formatArgs)
    }

    /** [getString] with its format args as a list. */
    fun format(key: String, formatArgs: List<Any>): String {
        val snap = current.get()
        return format(snap, key, lookup(snap, key), formatArgs.toTypedArray())
    }

    private fun lookup(snap: Snapshot, key: String): String =
        snap.table[key] ?: snap.missing[key] ?: missing(snap, key)

    private fun missing(snap: Snapshot, key: String): String {
        val placeholder = "!!$key!!"
        if (snap.missing.putIfAbsent(key, placeholder) == null) {
            logger.log("Missing string key: $key (locale ${snap.locale})", LogLevel.WARN, source = logSource)
        }
        return placeholder
    }

    private fun format(snap: Snapshot, key: String, fmt: String, args: Array<out Any>): String = try {
        String.format(fmt, *args)
    } catch (e: IllegalFormatException) {
        if (snap.badFormats.add(key)) logger.log("String $key does not match its arguments: '$fmt' (${e.message})", LogLevel.WARN, source = logSource)
        fmt
    }

    /**
     * Picks `key.<category>` by the current locale's plural rule (`zero` wins for 0 when defined), falling back to
     * `key.other`. The first format argument is the quantity.
     */
    fun getQuantityString(key: String, quantity: Int, vararg formatArgs: Any): String =
        quantityString(key, quantity, formatArgs)

    /** [getQuantityString] with its other format args as a list. */
    fun formatQuantity(key: String, quantity: Int, formatArgs: List<Any>): String =
        quantityString(key, quantity, formatArgs.toTypedArray())

    private fun quantityString(key: String, quantity: Int, formatArgs: Array<out Any>): String {
        val snap = current.get()
        val table = snap.table
        val candidates = listOfNotNull(
            if (quantity == 0) "$key.zero" else null,
            "$key.${PluralRules.category(snap.locale, quantity).suffix}",
            "$key.other",
        )
        val resourceKey = candidates.firstOrNull { table.containsKey(it) } ?: "$key.other"
        val args = Array(formatArgs.size + 1) { if (it == 0) quantity else formatArgs[it - 1] }
        return format(snap, resourceKey, lookup(snap, resourceKey), args)
    }
}
