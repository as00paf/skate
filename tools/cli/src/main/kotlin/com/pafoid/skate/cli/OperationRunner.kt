package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.DiskRefusal
import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.OperationDocs
import com.pafoid.skate.editor.operations.OperationSearch
import com.pafoid.skate.editor.operations.QueryOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.editor.operations.findProjectFile
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.assets.serialization.array
import com.pafoid.skate.engine.assets.serialization.bool
import com.pafoid.skate.engine.assets.serialization.string
import com.pafoid.skate.engine.assets.serialization.strings
import com.pafoid.skate.engine.assets.serialization.textOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File

class OperationRunner(
    private val out: (String) -> Unit = ::println,
    private val err: (String) -> Unit = { System.err.println(it) },
    private val log: (String) -> Unit = { System.err.println(it) },
    private val openSession: (File, (String) -> Unit) -> EditorSession = { file, console ->
        headlessEditorSession(file) { text, _ -> console(text) }
    },
    private val newSession: () -> EditorSession = { emptyHeadlessEditorSession { text, _ -> log(text) } },
) {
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
        if (dryRun) {
            onCopy(project) { copy ->
                withSession(copy.projectFile.path, save = false) { session ->
                    session.isDryRun = true
                    invokeOnCopy(session, copy, BatchCall("", id, args))
                }
            }
        } else {
            withSession(project) { session -> invoke(session, id, args) }
        }

    fun call(call: OperationCall): Int =
        withSession(call.project) { session -> invoke(session, call.op, call.args) }

    fun validate(project: String): Int {
        val session = try {
            openSession(File(project), log)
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
            report.strings("warnings").forEach { out("warning: $it") }
            report.strings("errors").forEach { err("error: $it") }
            val valid = report.bool("valid") == true
            out(if (valid) "Project is valid (${report.string("sceneCount")} scenes)" else "Project is invalid")
            return if (valid) 0 else 1
        } finally {
            session.close()
        }
    }

    fun batch(project: String, file: File, dryRun: Boolean): Int {
        if (!file.isFile) {
            err("skate: batch file not found: ${file.path}")
            return 1
        }
        val calls = file.readLines().withIndex().filter { (_, l) -> l.isNotBlank() && !l.trimStart().startsWith("#") }.map { (i, line) ->
            try {
                val call = Json.parseToJsonElement(line).jsonObject
                val id = call.string("op") ?: throw OpFailure("no \"op\"")
                if (EditorOperations.find(id) == null) throw OpFailure(unknownOperation(id))
                BatchCall("${file.name}:${i + 1}: ", id, call["args"]?.jsonObject ?: JsonObject(emptyMap()))
            } catch (e: Exception) {
                err("skate: ${file.name}:${i + 1}: ${e.message?.lineSequence()?.firstOrNull()}")
                return 2
            }
        }
        return onCopy(project, needsAll = !dryRun) { copy ->
            var saved: String? = null
            val code = withSession(copy.projectFile.path, save = !dryRun, onSaved = { saved = it }) { session ->
                session.isDryRun = dryRun
                calls.all { invokeOnCopy(session, copy, it) }
            }
            if (code == 0 && !dryRun) copy.save()
            saved?.let(out)
            code
        }
    }

    private fun onCopy(
        project: String,
        needsAll: Boolean = false,
        body: OperationRunner.(ProjectCopy) -> Int,
    ): Int = try {
        val projectFile = findProjectFile(File(project)).absoluteFile.normalize()
        if (needsAll) ProjectSave.refuseAfterInterruption(projectFile.parentFile)
        ProjectCopy.of(projectFile, needsAll, log).use { copy ->
            OperationRunner(
                out = { out(copy.shown(it)) },
                err = { err(copy.shown(it)) },
                log = { log(copy.shown(it)) },
                openSession = openSession,
                newSession = newSession,
            ).body(copy)
        }
    } catch (e: OpFailure) {
        err("skate: ${e.message}")
        1
    }

    private fun invokeOnCopy(session: EditorSession, copy: ProjectCopy, call: BatchCall): Boolean {
        val args = try {
            copy.args(call.op, call.args, session.isDryRun)
        } catch (e: OpFailure) {
            err("skate: ${call.at}${call.op}: ${e.message}")
            return false
        }
        return invoke(session, call.op, args, call.at)
    }

    private fun invoke(session: EditorSession, id: String, args: JsonObject, at: String = ""): Boolean {
        val op = EditorOperations.find(id)
        val result = op?.invoke(session, args) ?: OpResult.Failed(unknownOperation(id))
        return when (result) {
            is OpResult.Ok -> {
                out(result.data.toString())
                if (result.hasErrors) {
                    err("skate: $at$id: errors were logged (see \"errors\" in the result)")
                    errorLines(result.data).forEach { err("  $it") }
                }
                !result.hasErrors
            }
            is OpResult.Failed -> {
                err("skate: $at$id: ${result.message}")
                false
            }
        }
    }

    private fun withSession(
        project: String?,
        save: Boolean = true,
        onSaved: (String) -> Unit = out,
        body: (EditorSession) -> Boolean,
    ): Int {
        val session = try {
            project?.let { openSession(File(it), log) } ?: newSession()
        } catch (e: OpFailure) {
            err("skate: ${e.message}")
            return 1
        }
        session.disk.refusal = DiskRefusal.RUN_AGAIN
        return try {
            runAndSave(session, save, onSaved, body)
        } finally {
            runCatching { session.engine.sceneManager.flushSaves() }
            session.close()
        }
    }

    private fun runAndSave(
        session: EditorSession,
        save: Boolean,
        onSaved: (String) -> Unit,
        body: (EditorSession) -> Boolean,
    ): Int = try {
        if (!body(session)) {
            1
        } else {
            if (session.hasChanges && save) {
                session.save()
                onSaved(buildJsonObject { put("saved", session.projectFile.path) }.toString())
            }
            0
        }
    } catch (e: OpFailure) {
        err("skate: ${e.message}")
        1
    }
}

private data class BatchCall(val at: String, val op: String, val args: JsonObject)

private fun unknownOperation(id: String) = "Unknown operation '$id' (see 'skate ops')"

private fun errorLines(data: JsonElement): List<String> =
    ((data as? JsonObject)?.array("errors")).orEmpty().map { e ->
        val o = e as? JsonObject ?: return@map e.textOrNull() ?: e.toString()
        val where = listOfNotNull(o.string("path"), o.string("line"), o.string("column")).joinToString(":")
        "$where: ${o.string("message").orEmpty()}"
    }
