package com.pafoid.skate.editor.scripting.code

import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

object CodeFingerprint {
    val EXTENSIONS: Set<String> = setOf(CodeTemplates.EXTENSION) + ScriptLanguage.ALL_EXTENSIONS

    fun of(codeDir: File): Map<String, Pair<Long, Long>> {
        if (!codeDir.isDirectory) return emptyMap()
        return codeDir.walkTopDown()
            .filter { it.isFile && it.extension.lowercase() in EXTENSIONS }
            .associate { it.relativeTo(codeDir).invariantSeparatorsPath to (it.lastModified() to it.length()) }
    }
}

class CodeChangeDebounce(private val debounceMillis: Long = DEBOUNCE_MILLIS) {
    private var seen: Map<String, Pair<Long, Long>>? = null
    private var changedAt: Long? = null

    fun observe(fingerprint: Map<String, Pair<Long, Long>>, nowMillis: Long): Boolean {
        val previous = seen
        if (previous == null) {
            seen = fingerprint
            return false
        }
        if (fingerprint != previous) {
            seen = fingerprint
            changedAt = nowMillis
            return false
        }
        val since = changedAt ?: return false
        if (nowMillis - since < debounceMillis) return false
        changedAt = null
        return true
    }

    companion object {
        const val DEBOUNCE_MILLIS = 300L
    }
}

class CodeWatcher(
    private val codeDir: File,
    private val onChanged: () -> Unit,
    private val pollMillis: Long = POLL_MILLIS,
    private val debounce: CodeChangeDebounce = CodeChangeDebounce(),
) : AutoCloseable {
    private var executor: ScheduledExecutorService? = null

    fun start() {
        if (executor != null) return
        debounce.observe(CodeFingerprint.of(codeDir), System.currentTimeMillis())
        executor = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "skate-code-watcher").apply { isDaemon = true } }
            .also { it.scheduleWithFixedDelay(::poll, pollMillis, pollMillis, TimeUnit.MILLISECONDS) }
    }

    fun poll() {
        try {
            if (debounce.observe(CodeFingerprint.of(codeDir), System.currentTimeMillis())) onChanged()
        } catch (_: Exception) {
        }
    }

    override fun close() {
        executor?.shutdownNow()
        executor = null
    }

    companion object {
        const val POLL_MILLIS = 100L
    }
}
