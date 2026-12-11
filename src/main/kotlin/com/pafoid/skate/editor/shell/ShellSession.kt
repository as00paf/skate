package com.pafoid.skate.editor.shell

import java.io.File
import java.nio.charset.Charset
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

sealed interface ShellStatus {
    data object Idle : ShellStatus
    data class Running(val command: String, val startedAtMs: Long) : ShellStatus
    data class Exited(val command: String, val exitCode: Int, val durationMs: Long) : ShellStatus
    data class Cancelled(val command: String, val durationMs: Long) : ShellStatus
    data class Failed(val command: String, val message: String) : ShellStatus
}

data class ShellLine(val text: String, val kind: Kind = Kind.OUTPUT, val key: String? = null, val args: List<Any> = emptyList()) {
    enum class Kind { COMMAND, OUTPUT, INFO, ERROR }
}

/**
 * Runs one shell command at a time without blocking the caller (the editor's UI thread): the process and its output
 * reader live on background threads, output lines are queued and the UI takes them with [drain] each frame.
 */
class ShellSession(
    private val shellPrefix: List<String> = defaultShell(),
    private val charset: Charset = nativeCharset(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val maxPending: Int = MAX_PENDING,
) {
    companion object {
        private val ANSI = Regex("\u001B\\[[0-9;?]*[ -/]*[@-~]")

        /** Lines kept while nobody drains (Shell panel closed); older ones are dropped. */
        const val MAX_PENDING = 5000

        fun isWindows(os: String = System.getProperty("os.name")) = os.lowercase().contains("win")

        fun defaultShell(os: String = System.getProperty("os.name")): List<String> =
            if (isWindows(os)) listOf("cmd.exe", "/c") else listOf("sh", "-c")

        /** Console encoding of the OS (what cmd.exe and child processes print in), falling back to the JVM default. */
        fun nativeCharset(): Charset =
            System.getProperty("native.encoding")?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charset.defaultCharset()

        /** Removes ANSI colour/cursor escapes and a trailing CR, which a plain ImGui text view would show as junk. */
        fun clean(line: String): String = ANSI.replace(line, "").removeSuffix("\r")
    }

    private val pending = ConcurrentLinkedQueue<ShellLine>()
    private val pendingCount = AtomicInteger()

    private fun enqueue(line: ShellLine) {
        pending.add(line)
        if (pendingCount.incrementAndGet() > maxPending && pending.poll() != null) pendingCount.decrementAndGet()
    }

    @Volatile var status: ShellStatus = ShellStatus.Idle
        private set

    @Volatile private var process: Process? = null
    @Volatile private var cancelRequested = false
    private var worker: Thread? = null

    val isRunning: Boolean get() = status is ShellStatus.Running

    @Synchronized
    fun run(command: String, workingDir: File): Boolean {
        val line = command.trim()
        if (line.isEmpty() || isRunning) return false
        cancelRequested = false
        val started = clock()
        status = ShellStatus.Running(line, started)
        enqueue(ShellLine("> $line", ShellLine.Kind.COMMAND))
        worker = Thread({ execute(line, workingDir, started) }, "shell-panel").apply { isDaemon = true; start() }
        return true
    }

    private fun execute(line: String, workingDir: File, started: Long) {
        try {
            val p = ProcessBuilder(shellPrefix + line).directory(workingDir).redirectErrorStream(true).start()
            // No interactive input: prompts (del /p, pause, git commit) see end-of-input instead of hanging forever.
            p.outputStream.close()
            process = p
            if (cancelRequested) killTree(p)
            p.inputStream.bufferedReader(charset).useLines { lines -> lines.forEach { enqueue(ShellLine(clean(it))) } }
            val code = p.waitFor()
            val duration = clock() - started
            status = if (cancelRequested) {
                enqueue(ShellLine("Cancelled after $duration ms", ShellLine.Kind.INFO, "shell.line.cancelled", listOf(duration)))
                ShellStatus.Cancelled(line, duration)
            } else {
                val kind = if (code == 0) ShellLine.Kind.INFO else ShellLine.Kind.ERROR
                enqueue(ShellLine("Exited with code $code in $duration ms", kind, "shell.line.exited", listOf(code, duration)))
                ShellStatus.Exited(line, code, duration)
            }
        } catch (e: Exception) {
            val reason = e.message ?: e.javaClass.simpleName
            enqueue(ShellLine("Could not run: $reason", ShellLine.Kind.ERROR, "shell.line.failed", listOf(reason)))
            status = ShellStatus.Failed(line, e.message ?: e.javaClass.simpleName)
        } finally {
            process = null
        }
    }

    fun cancel() {
        if (!isRunning) return
        cancelRequested = true
        process?.let { killTree(it) }
    }

    private fun killTree(p: Process) {
        p.descendants().forEach { it.destroyForcibly() }
        p.destroyForcibly()
    }

    /** Lines produced since the last call, oldest first. Safe to call from any thread. */
    fun drain(max: Int = Int.MAX_VALUE): List<ShellLine> {
        val out = ArrayList<ShellLine>()
        while (out.size < max) {
            out.add(pending.poll() ?: break)
            pendingCount.decrementAndGet()
        }
        return out
    }

    fun await(timeoutMs: Long): Boolean {
        val w = worker ?: return true
        w.join(timeoutMs)
        return !w.isAlive
    }

    /** Cancels and waits briefly; call when the editor closes so no orphan Gradle daemon client is left. */
    fun shutdown() {
        cancel()
        await(TimeUnit.SECONDS.toMillis(2))
    }
}
