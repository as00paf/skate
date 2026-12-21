package com.pafoid.skate.editor.ui.windows.tests

import com.pafoid.skate.editor.operations.CaptureOps
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ScenarioFiles
import com.pafoid.skate.editor.operations.ScenarioOps
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

enum class ScenarioStatus { NOT_RUN, RUNNING, PASS, FAIL, SKIPPED }

data class ScenarioCheckRow(val line: Int, val expect: String, val status: String, val detail: String)

/** One scenario of the project: [path] is relative to the project folder; the rest is empty until it has run. */
data class ScenarioEntry(
    val path: String,
    val name: String,
    val status: ScenarioStatus = ScenarioStatus.NOT_RUN,
    val mode: String = "",
    val note: String? = null,
    val checks: List<ScenarioCheckRow> = emptyList(),
    /** The run could not even report checks (an unreadable file, a failed operation). */
    val error: String? = null,
) {
    val failedChecks: List<ScenarioCheckRow> get() = checks.filter { it.status == "fail" }
}

object ScenarioResults {
    fun listing(projectDir: File): List<ScenarioEntry> = ScenarioFiles.discover(projectDir).map { file ->
        ScenarioEntry(relative(file, projectDir), file.name.removeSuffix(ScenarioFiles.EXTENSION))
    }

    /** The first scenario of a `scenario.run` result [data], as an entry for [path]. */
    fun parse(path: String, fallbackName: String, data: JsonObject): ScenarioEntry {
        val report = (data["scenarios"] as? JsonArray)?.firstOrNull() as? JsonObject
            ?: return ScenarioEntry(path, fallbackName, ScenarioStatus.FAIL, error = "The run reported no scenario")
        val status = when (report.text("status")) {
            ScenarioOps.PASSED -> ScenarioStatus.PASS
            ScenarioOps.SKIPPED -> ScenarioStatus.SKIPPED
            else -> ScenarioStatus.FAIL
        }
        val checks = (report["checks"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.map { c ->
            ScenarioCheckRow(
                (c["line"] as? JsonPrimitive)?.intOrNull ?: 1,
                c.text("expect").orEmpty(),
                c.text("status").orEmpty(),
                c.text("detail").orEmpty(),
            )
        }
        return ScenarioEntry(
            path,
            report.text("name") ?: fallbackName,
            status,
            report.text("mode").orEmpty(),
            report.text("note"),
            checks,
        )
    }

    fun failed(path: String, name: String, message: String) =
        ScenarioEntry(path, name, ScenarioStatus.FAIL, error = message)

    /**
     * The newest `compare.png` (baseline, shot and diff of the failed shots) that a run of [name] left under the
     * project's captures, or null.
     */
    fun latestSheet(projectDir: File, name: String): File? {
        val runs = File(projectDir, "${CaptureOps.CAPTURES_DIR}/scenarios").listFiles { f -> f.isDirectory }
            ?: return null
        val folder = Regex("${Regex.escape(CaptureOps.safeName(name))}-\\d{8}-\\d{6}(-\\d+)?")
        return runs.filter { folder.matches(it.name) }
            .map { File(it, "compare.png") }
            .filter { it.isFile }
            .maxByOrNull { it.lastModified() }
    }

    private fun relative(file: File, projectDir: File): String =
        file.absoluteFile.relativeTo(projectDir.absoluteFile).invariantSeparatorsPath

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}

/**
 * The Tests window's state. Runs happen on [executor], one scenario at a time through [run] (`scenario.run` of one
 * file, project-relative); the UI thread only reads [entries].
 */
class ScenarioTests(
    private val projectDir: () -> File?,
    private val run: (String) -> OpResult,
    private val executor: Executor,
) {
    private val results = ConcurrentHashMap<String, ScenarioEntry>()
    private val busy = AtomicBoolean(false)

    @Volatile
    private var listed: List<ScenarioEntry> = emptyList()

    val running: Boolean get() = busy.get()

    fun refresh() {
        val dir = projectDir()
        listed = if (dir == null) emptyList() else ScenarioResults.listing(dir)
        results.keys.retainAll(listed.map { it.path }.toSet())
    }

    /** The scenarios of the project with their latest result in this session. */
    val entries: List<ScenarioEntry> get() = listed.map { results[it.path] ?: it }

    fun sheet(entry: ScenarioEntry): File? =
        projectDir()?.let { ScenarioResults.latestSheet(it, entry.name) }.takeIf { entry.status == ScenarioStatus.FAIL }

    fun runAll() = start(entries.map { it.path })

    fun runOne(path: String) = start(listOf(path))

    private fun start(paths: List<String>) {
        if (paths.isEmpty() || !busy.compareAndSet(false, true)) return
        paths.forEach { path -> results[path] = entryOf(path).copy(status = ScenarioStatus.RUNNING) }
        executor.execute {
            try {
                paths.forEach { path -> results[path] = runScenario(path) }
            } finally {
                busy.set(false)
            }
        }
    }

    private fun entryOf(path: String) = listed.first { it.path == path }

    // Whatever a run throws becomes that scenario's failure: the background task must always record a result.
    @Suppress("TooGenericExceptionCaught")
    private fun runScenario(path: String): ScenarioEntry {
        val name = entryOf(path).name
        return try {
            when (val result = run(path)) {
                is OpResult.Ok -> (result.data as? JsonObject)?.let { ScenarioResults.parse(path, name, it) }
                    ?: ScenarioResults.failed(path, name, "The run reported no result")
                is OpResult.Failed -> ScenarioResults.failed(path, name, result.message)
            }
        } catch (e: Exception) {
            ScenarioResults.failed(path, name, e.message ?: e::class.simpleName.orEmpty())
        }
    }
}
