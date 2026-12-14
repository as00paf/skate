package com.pafoid.skate.engine.assets.loading

import java.io.File

/** A change fires once the file is stable for two polls, so half-written files are not loaded. Main thread. */
class AssetReloader(private val onError: (String, Throwable) -> Unit = { _, _ -> }) {

    private class Entry(val file: File, val reload: (File) -> Unit) {
        var stamp: Stamp = Stamp.of(file)
        var pending: Stamp? = null
    }

    private data class Stamp(val modified: Long, val length: Long) {
        companion object {
            fun of(file: File) = Stamp(file.lastModified(), file.length())
        }
    }

    private val entries = LinkedHashMap<String, Entry>()

    val watchedKeys: Set<String> get() = entries.keys

    fun watch(key: String, file: File, reload: (File) -> Unit) {
        if (key !in entries) entries[key] = Entry(file, reload)
    }

    fun unwatch(key: String) {
        entries.remove(key)
    }

    fun poll(): List<String> {
        val reloaded = ArrayList<String>()
        for ((key, entry) in entries.toList()) {
            if (!entry.file.exists()) continue
            val now = Stamp.of(entry.file)
            val pending = entry.pending
            when {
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
        /** [last] [Long.MIN_VALUE] means never. A clock that went back counts as due, so polling never stalls. */
        fun isPollDue(last: Long, now: Long, intervalMs: Long): Boolean =
            last == Long.MIN_VALUE || now < last || now - last >= intervalMs
    }
}
