package com.pafoid.skate.editor.animation.mocap

import com.pafoid.skate.engine.assets.serialization.float
import com.pafoid.skate.engine.assets.serialization.lenientJson
import com.pafoid.skate.engine.assets.serialization.string
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.BufferedReader
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

interface MocapProcess {
    val stdout: BufferedReader
    val stderr: BufferedReader
    fun waitFor(timeoutMs: Long): Int?
    fun destroy()
}

fun interface ProcessLauncher {
    fun launch(argv: List<String>, workDir: File?): MocapProcess
}

class RunResult(val exitCode: Int?, val messages: List<JsonObject>, val stderrTail: List<String>, val cancelled: Boolean, val timedOut: Boolean) {
    val ok: Boolean get() = exitCode == 0 && !cancelled && !timedOut

    fun errorSummary(): String = messages.lastOrNull { "error" in it }?.string("error")
        ?: stderrTail.lastOrNull { it.isNotBlank() }
        ?: when { cancelled -> "cancelled"; timedOut -> "timed out"; else -> "exit code $exitCode" }
}

class MocapProcessRunner(private val launcher: ProcessLauncher = SYSTEM, private val timeoutMs: Long = 60 * 60 * 1000L) {
    fun run(argv: List<String>, workDir: File? = null, cancel: AtomicBoolean = AtomicBoolean(false), onProgress: (Float) -> Unit = {}): RunResult {
        val process = try {
            launcher.launch(argv, workDir)
        } catch (e: Exception) {
            val error = JsonPrimitive("Could not start ${argv.firstOrNull()}: ${e.message}")
            return RunResult(null, listOf(JsonObject(mapOf("error" to error))), emptyList(), false, false)
        }
        val stderr = ArrayDeque<String>()
        val errReader = Thread {
            runCatching { process.stderr.forEachLine { synchronized(stderr) { stderr.addLast(it); if (stderr.size > 40) stderr.removeFirst() } } }
        }.apply { isDaemon = true; start() }

        val messages = ArrayList<JsonObject>()
        val watchdog = Thread {
            while (!Thread.currentThread().isInterrupted) {
                if (cancel.get()) { process.destroy(); return@Thread }
                try { Thread.sleep(100) } catch (_: InterruptedException) { return@Thread }
            }
        }.apply { isDaemon = true; start() }
        try {
            runCatching {
                process.stdout.forEachLine { line ->
                    val obj = runCatching { lenientJson.parseToJsonElement(line.trim()).jsonObject }.getOrNull()
                        ?: return@forEachLine
                    val progress = obj.float("progress")
                    if (progress != null && obj.size == 1) onProgress(progress.coerceIn(0f, 1f)) else messages += obj
                }
            }
            val code = process.waitFor(timeoutMs)
            if (code == null) process.destroy()
            errReader.join(1000)
            return RunResult(code, messages, synchronized(stderr) { stderr.toList() }, cancel.get(), code == null)
        } finally {
            watchdog.interrupt()
        }
    }
}

private val SYSTEM = ProcessLauncher { argv, dir ->
    val p = ProcessBuilder(argv).apply { if (dir != null) directory(dir) }.start()
    object : MocapProcess {
        override val stdout = p.inputStream.bufferedReader()
        override val stderr = p.errorStream.bufferedReader()
        override fun waitFor(timeoutMs: Long): Int? = if (p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) p.exitValue() else null
        override fun destroy() { p.descendants().forEach { it.destroyForcibly() }; p.destroyForcibly() }
    }
}
