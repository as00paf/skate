package com.pafoid.skate.editor.ui.windows.tests

import com.pafoid.skate.editor.operations.CaptureOps
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ScenarioFiles
import com.pafoid.skate.editor.operations.ScenarioOps
import com.pafoid.skate.editor.tools.external.CancelToken
import com.pafoid.skate.engine.assets.serialization.array
import com.pafoid.skate.engine.assets.serialization.int
import com.pafoid.skate.engine.assets.serialization.string
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

enum class ScenarioStatus { NOT_RUN, RUNNING, PASS, FAIL, SKIPPED }

data class ScenarioCheckRow(val line: Int, val expect: String, val status: String, val detail: String)

data class ScenarioEntry(
    val path: String,
    val name: String,
    val status: ScenarioStatus = ScenarioStatus.NOT_RUN,
    val mode: String = "",
    val note: String? = null,
    val checks: List<ScenarioCheckRow> = emptyList(),
    val error: String? = null,
) {
    val failedChecks: List<ScenarioCheckRow> get() = checks.filter { it.status == "fail" }
}

object ScenarioResults {
    fun listing(projectDir: File): List<ScenarioEntry> = ScenarioFiles.discover(projectDir).map { file ->
        ScenarioEntry(relative(file, projectDir), file.name.removeSuffix(ScenarioFiles.EXTENSION))
    }

    fun parse(path: String, fallbackName: String, data: JsonObject): ScenarioEntry {
        val report = data.array("scenarios")?.firstOrNull() as? JsonObject
            ?: return ScenarioEntry(path, fallbackName, ScenarioStatus.FAIL, error = "The run reported no scenario")
        val status = when (report.string("status")) {
            ScenarioOps.PASSED -> ScenarioStatus.PASS
            ScenarioOps.SKIPPED -> ScenarioStatus.SKIPPED
            else -> ScenarioStatus.FAIL
        }
        val checks = report.array("checks").orEmpty().mapNotNull { it as? JsonObject }.map { c ->
            ScenarioCheckRow(
                c.int("line") ?: 1,
                c.string("expect").orEmpty(),
                c.string("status").orEmpty(),
                c.string("detail").orEmpty(),
            )
        }
        return ScenarioEntry(
            path,
            report.string("name") ?: fallbackName,
            status,
            report.string("mode").orEmpty(),
            report.string("note"),
            checks,
        )
    }

    fun failed(path: String, name: String, message: String) =
        ScenarioEntry(path, name, ScenarioStatus.FAIL, error = message)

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
}

class ScenarioTests(
    private val projectDir: () -> File?,
    private val run: (List<String>, CancelToken, (String, OpResult) -> Unit) -> Unit,
    private val executor: Executor,
) {
    private val results = ConcurrentHashMap<String, ScenarioEntry>()
    private val busy = AtomicBoolean(false)
    private var listedDir: File? = null

    @Volatile
    private var current: CancelToken? = null

    @Volatile
    private var listed: List<ScenarioEntry> = emptyList()

    val running: Boolean get() = busy.get()

    fun refresh() {
        val dir = projectDir()
        if (dir != listedDir) results.clear()
        listedDir = dir
        listed = if (dir == null) emptyList() else ScenarioResults.listing(dir)
        results.keys.retainAll(listed.map { it.path }.toSet())
    }

    fun followProject() {
        if (projectDir() != listedDir) refresh()
    }

    val entries: List<ScenarioEntry> get() = listed.map { results[it.path] ?: it }

    fun sheet(entry: ScenarioEntry): File? =
        projectDir()?.let { ScenarioResults.latestSheet(it, entry.name) }.takeIf { entry.status == ScenarioStatus.FAIL }

    fun runAll() = start(entries)

    fun runOne(path: String) = start(entries.filter { it.path == path })

    fun stop() {
        current?.cancel()
    }

    private fun start(started: List<ScenarioEntry>) {
        if (started.isEmpty() || !busy.compareAndSet(false, true)) return
        val names = started.associate { it.path to it.name }
        val cancel = CancelToken().also { current = it }
        names.forEach { (path, name) -> results[path] = ScenarioEntry(path, name, ScenarioStatus.RUNNING) }
        executor.execute {
            try {
                run(names.keys.toList(), cancel) { path, result ->
                    if (!cancel.isCancelled) results[path] = entry(path, names.getValue(path), result)
                }
            } catch (e: IOException) {
                fail(names, e.message.orEmpty())
            } catch (e: OpFailure) {
                fail(names, e.message.orEmpty())
            } finally {
                names.keys.forEach { path ->
                    results.computeIfPresent(path) { _, entry -> entry.takeIf { it.status != ScenarioStatus.RUNNING } }
                }
                busy.set(false)
            }
        }
    }

    private fun fail(names: Map<String, String>, message: String) = names.forEach { (path, name) ->
        results.computeIfPresent(path) { _, entry ->
            if (entry.status == ScenarioStatus.RUNNING) ScenarioResults.failed(path, name, message) else entry
        }
    }

    private fun entry(path: String, name: String, result: OpResult): ScenarioEntry = when (result) {
        is OpResult.Ok -> (result.data as? JsonObject)?.let { ScenarioResults.parse(path, name, it) }
            ?: ScenarioResults.failed(path, name, "The run reported no result")
        is OpResult.Failed -> ScenarioResults.failed(path, name, result.message)
    }
}
