package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.OperationDocs
import com.pafoid.skate.editor.operations.OperationSearch
import com.pafoid.skate.editor.operations.QueryOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.editor.operations.headlessEditorSession
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File

/**
 * `skate ops`, `skate op`, `skate batch` and the command aliases: [EditorOperations] on a headless session. Results
 * go to [out] as one JSON value per operation, engine logs to [log]; edits are saved when every operation succeeded,
 * unless it is a dry run. [newSession] is the session with no project, for `project.create`.
 */
class OperationRunner(
    private val out: (String) -> Unit = ::println,
    private val err: (String) -> Unit = { System.err.println(it) },
    private val log: (String) -> Unit = { System.err.println(it) },
    private val openSession: (File) -> EditorSession = { headlessEditorSession(it) { text, _ -> log(text) } },
    private val newSession: () -> EditorSession = { emptyHeadlessEditorSession { text, _ -> log(text) } },
) {
    /** `skate ops`: every operation of [area] (all when null), or only those matching [grep] ([OperationSearch]). */
    fun list(area: String?, grep: String? = null): Int {
        val areas = EditorOperations.all.map { it.area }.distinct()
        if (area != null && area !in areas) {
            err("skate: no operations in area '$area' (areas: ${areas.joinToString()})")
            return 1
        }
        val ops = if (grep != null) OperationSearch.search(grep, area) else EditorOperations.all.filter { area == null || it.area == area }
        if (ops.isEmpty()) {
            err("skate: no operation matches '$grep'${area?.let { " in area '$it'" }.orEmpty()}; try fewer or other words")
            return 1
        }
        ops.forEach { op ->
            out("${op.id}  [${OperationDocs.kind(op)}]  ${op.description}")
            op.params.forEach { p ->
                out("    --${p.name} <${p.type.name.lowercase()}>${if (p.required) " (required)" else ""}  ${p.doc}")
            }
        }
        return 0
    }

    fun run(id: String, project: String, args: JsonObject, dryRun: Boolean): Int =
        withSession(project, dryRun) { session -> invoke(session, id, args) }

    /** A command alias ([CliCommand.operationCall]). */
    fun call(call: OperationCall): Int = withSession(call.project, dryRun = false) { session -> invoke(session, call.op, call.args) }

    /**
     * `skate validate`: `project.validate`, printed as lines, exit code 1 when the project is invalid. A project the
     * editor cannot open is invalid too.
     */
    fun validate(project: String): Int {
        val session = try {
            openSession(File(project))
        } catch (e: OpFailure) {
            err("error: ${e.message}")
            out("Project is invalid")
            return 1
        }
        try {
            val report = when (val r = QueryOps.validate.invoke(session, JsonObject(emptyMap()))) {
                is OpResult.Ok -> r.data.jsonObject
                is OpResult.Failed -> {
                    err("error: ${r.message}")
                    out("Project is invalid")
                    return 1
                }
            }
            fun lines(key: String) = report[key]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
            lines("warnings").forEach { out("warning: $it") }
            lines("errors").forEach { err("error: $it") }
            val valid = report["valid"]?.jsonPrimitive?.booleanOrNull == true
            out(if (valid) "Project is valid (${report["sceneCount"]?.jsonPrimitive?.contentOrNull} scenes)" else "Project is invalid")
            return if (valid) 0 else 1
        } finally {
            session.close()
        }
    }

    /** One `{"op": <id>, "args": {...}}` per line; blank lines and lines starting with `#` are skipped. */
    fun batch(project: String, file: File, dryRun: Boolean): Int {
        if (!file.isFile) {
            err("skate: batch file not found: ${file.path}")
            return 1
        }
        val calls = file.readLines().withIndex().filter { (_, l) -> l.isNotBlank() && !l.trimStart().startsWith("#") }.map { (i, line) ->
            try {
                val call = Json.parseToJsonElement(line).jsonObject
                val id = call["op"]?.jsonPrimitive?.contentOrNull ?: throw OpFailure("no \"op\"")
                id to (call["args"]?.jsonObject ?: JsonObject(emptyMap()))
            } catch (e: Exception) {
                err("skate: ${file.name}:${i + 1}: ${e.message?.lineSequence()?.firstOrNull()}")
                return 2
            }
        }
        // A batch that fails saves nothing either: the files its first lines wrote go back too.
        return withSession(project, dryRun, rollback = true) { session ->
            calls.all { (id, args) -> invoke(session, id, args) }
        }
    }

    /** The result's `errors`, one line each: a string as it is, a `{path, line, column, message}` as `path:line:column: message`. */
    private fun errorLines(data: JsonElement): List<String> =
        ((data as? JsonObject)?.get("errors") as? JsonArray).orEmpty().map { e ->
            val o = e as? JsonObject ?: return@map (e as? JsonPrimitive)?.contentOrNull ?: e.toString()
            fun part(key: String) = (o[key] as? JsonPrimitive)?.contentOrNull
            listOfNotNull(part("path"), part("line"), part("column")).joinToString(":") + ": " + part("message").orEmpty()
        }

    private fun invoke(session: EditorSession, id: String, args: JsonObject): Boolean {
        val op = EditorOperations.find(id)
        val result = op?.invoke(session, args) ?: OpResult.Failed("Unknown operation '$id' (see 'skate ops')")
        return when (result) {
            is OpResult.Ok -> {
                out(result.data.toString())
                // A pixel operation that logged errors: the result (and its files) are there, the run is still a failure.
                if (result.hasErrors) {
                    err("skate: $id: errors were logged (see \"errors\" in the result)")
                    errorLines(result.data).forEach { err("  $it") }
                }
                !result.hasErrors
            }
            is OpResult.Failed -> {
                err("skate: $id: ${result.message}")
                false
            }
        }
    }

    /**
     * Runs [body] on a session of [project] and saves its edits when it succeeds, unless [dryRun]. A dry run, and a
     * failed run when [rollback], also puts back the files operations wrote themselves ([ProjectRollback]).
     */
    private fun withSession(
        project: String?,
        dryRun: Boolean,
        rollback: Boolean = false,
        body: (EditorSession) -> Boolean,
    ): Int {
        val session = try {
            project?.let { openSession(File(it)) } ?: newSession()
        } catch (e: OpFailure) {
            err("skate: ${e.message}")
            return 1
        }
        // After the open: files the open itself writes are not the operations'.
        val snapshot =
            ProjectRollback.takeIf(project != null && (dryRun || rollback)) { session.projectFile.parentFile }
        var code = 1
        try {
            code = runAndSave(session, dryRun, body)
        } finally {
            // Scene files are written on a background thread: all of them must be on disk before the rollback.
            if (snapshot != null) runCatching { session.engine.sceneManager.flushSaves() }
            session.close()
            if (snapshot != null) {
                if (dryRun || code != 0) reportRollback(snapshot.restore(), dryRun) else snapshot.discard()
            }
        }
        return code
    }

    /** Runs [body], then saves the session's edits unless [dryRun]; the exit code. */
    private fun runAndSave(session: EditorSession, dryRun: Boolean, body: (EditorSession) -> Boolean): Int = try {
        if (!body(session)) {
            1
        } else {
            if (session.hasChanges && !dryRun) {
                session.save()
                out(buildJsonObject { put("saved", session.projectFile.path) }.toString())
            }
            0
        }
    } catch (e: OpFailure) {
        err("skate: ${e.message}")
        1
    }

    private fun reportRollback(result: ProjectRollback.Result, dryRun: Boolean) {
        if (result.isEmpty) return
        val why = if (dryRun) "dry run" else "the run failed"
        if (result.deleted.isNotEmpty() || result.restored.isNotEmpty()) {
            val counts = "removed ${result.deleted.size} new and put back ${result.restored.size} changed"
            log("skate: $why: $counts project file(s)")
        }
        if (result.notRestored.isNotEmpty()) err("skate: $why: could not put back ${result.notRestored.joinToString()}")
    }
}
