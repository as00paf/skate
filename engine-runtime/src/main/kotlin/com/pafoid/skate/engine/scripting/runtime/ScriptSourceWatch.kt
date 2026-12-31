package com.pafoid.skate.engine.scripting.runtime

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

/** Changes when the file does; null when there is no such file. */
internal fun fileStamp(file: File): Any? = try {
    Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)
        .takeIf { it.isRegularFile }
        ?.let { it.lastModifiedTime() to it.size() }
} catch (_: IOException) {
    null
}

/**
 * The newest known source of each script path. [check] compares the stamps on [executor] and reads only the sources
 * whose stamp changed; everything else runs on the caller's thread.
 */
internal class ScriptSourceWatch(
    private val stampOf: (String) -> Any?,
    private val readSource: (String) -> String?,
    private val executor: Executor,
) {
    private class Source(val stamp: Any?, val text: String?)

    private val sources = HashMap<String, Source>()
    private var running: CompletableFuture<Map<String, Source>>? = null
    private var checked: Map<String, Source?> = emptyMap()

    fun textOf(path: String): String? = sources[path]?.text

    /** Reads the source now. The stamp is taken first, so an edit during the read shows at the next [check]. */
    fun read(path: String): String? {
        val stamp = stampOf(path)
        val text = readSource(path)
        sources[path] = Source(stamp, text)
        return text
    }

    /** Skipped while the last check still runs. */
    fun check(paths: Set<String>) {
        if (running != null) return
        val known = paths.associateWith { sources[it] }
        checked = known
        running = runCatching { CompletableFuture.supplyAsync({ changedSince(known) }, executor) }.getOrNull()
    }

    /** True once after each check that found a change, which [textOf] then gives. */
    fun collect(): Boolean {
        val done = running?.takeIf { it.isDone } ?: return false
        running = null
        val changed = runCatching { done.join() }.getOrDefault(emptyMap())
            .filterKeys { sources[it] === checked[it] }
        sources += changed
        return changed.isNotEmpty()
    }

    fun clear() {
        sources.clear()
        running = null
    }

    private fun changedSince(known: Map<String, Source?>): Map<String, Source> = buildMap {
        known.forEach { (path, source) ->
            runCatching { changeOf(path, source) }.getOrNull()?.let { put(path, it) }
        }
    }

    /** Null when nothing changed, or when the file is there but cannot be read yet: the next check tries again. */
    private fun changeOf(path: String, known: Source?): Source? {
        val stamp = stampOf(path)
        if (known != null && stamp == known.stamp) return null
        val text = readSource(path)
        return if (text == null && stamp != null) null else Source(stamp, text)
    }
}
