package com.pafoid.skate.engine.assets.loading

import java.io.File

/** A change fires once the file is stable for two polls, so half-written files are not loaded. Main thread. */
class AssetReloader(private val onError: (String, Throwable) -> Unit = { _, _ -> }) {

    private class Entry(val file: File, var stamp: Stamp?, val reload: (File) -> Unit) {
        var pending: Stamp? = null
    }

    internal data class Stamp(val modified: Long, val length: Long) {
        companion object {
            fun of(file: File) = Stamp(file.lastModified(), file.length())
        }
    }

    private val entries = LinkedHashMap<String, Entry>()

    val watchedKeys: Set<String> get() = entries.keys

    fun watch(key: String, file: File, reload: (File) -> Unit) {
        if (key !in entries) entries[key] = Entry(file, Stamp.of(file), reload)
    }

    /** As [watch], without looking at [file] now: a change counts from the first [apply] that has its stamp. */
    internal fun watchFromNextCheck(key: String, file: File, reload: (File) -> Unit) {
        if (key !in entries) entries[key] = Entry(file, null, reload)
    }

    fun unwatch(key: String) {
        entries.remove(key)
    }

    fun poll(): List<String> = apply(stampsOf(watchedFiles()))

    internal fun watchedFiles(): Map<String, File> = entries.mapValues { it.value.file }

    /** The second half of [poll], for [stamps] taken on another thread. */
    internal fun apply(stamps: Map<String, Stamp>): List<String> {
        val reloaded = ArrayList<String>()
        for ((key, now) in stamps) {
            val entry = entries[key] ?: continue
            val pending = entry.pending
            when {
                entry.stamp == null -> entry.stamp = now
                pending != null && pending == now -> {
                    entry.stamp = now
                    entry.pending = null
                    try {
                        entry.reload(entry.file)
                        reloaded += key
                    } catch (e: Exception) {
                        onError(key, e)
                    }
                }
                now != entry.stamp -> entry.pending = now
                else -> entry.pending = null
            }
        }
        return reloaded
    }

    companion object {
        /** Any thread. A missing file has none. */
        internal fun stampsOf(files: Map<String, File>): Map<String, Stamp> =
            files.filterValues { it.exists() }.mapValues { Stamp.of(it.value) }

        /** [last] [Long.MIN_VALUE] means never. A clock that went back counts as due, so polling never stalls. */
        fun isPollDue(last: Long, now: Long, intervalMs: Long): Boolean =
            last == Long.MIN_VALUE || now < last || now - last >= intervalMs
    }
}
