package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.headlessEditorSession
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File

/**
 * `skate ops`, `skate op` and `skate batch`: [EditorOperations] on a headless session. Results go to [out] as one
 * JSON value per operation, engine logs to [log]; edits are saved when every operation succeeded, unless it is a dry
 * run.
 */
class OperationRunner(
    private val out: (String) -> Unit = ::println,
    private val err: (String) -> Unit = { System.err.println(it) },
    private val log: (String) -> Unit = { System.err.println(it) },
    private val openSession: (File) -> EditorSession = { headlessEditorSession(it) { text, _ -> log(text) } },
) {
    fun list(area: String?): Int {
        val ops = EditorOperations.all.filter { area == null || it.area == area }
        if (ops.isEmpty()) {
            err("skate: no operations in area '$area' (areas: ${EditorOperations.all.map { it.area }.distinct().joinToString()})")
            return 1
        }
        ops.forEach { op ->
            out("${op.id}  [${op.kind.name.lowercase()}]  ${op.description}")
            op.params.forEach { p ->
                out("    --${p.name} <${p.type.name.lowercase()}>${if (p.required) " (required)" else ""}  ${p.doc}")
            }
        }
        return 0
    }

    fun run(id: String, project: String, args: JsonObject, dryRun: Boolean): Int =
        withSession(project, dryRun) { session -> invoke(session, id, args) }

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
        return withSession(project, dryRun) { session -> calls.all { (id, args) -> invoke(session, id, args) } }
    }

    private fun invoke(session: EditorSession, id: String, args: JsonObject): Boolean {
        val op = EditorOperations.find(id)
        val result = op?.invoke(session, args) ?: OpResult.Failed("Unknown operation '$id' (see 'skate ops')")
        return when (result) {
            is OpResult.Ok -> {
                out(result.data.toString())
                true
            }
            is OpResult.Failed -> {
                err("skate: $id: ${result.message}")
                false
            }
        }
    }

    private fun withSession(project: String, dryRun: Boolean, body: (EditorSession) -> Boolean): Int {
        val session = try {
            openSession(File(project))
        } catch (e: OpFailure) {
            err("skate: ${e.message}")
            return 1
        }
        try {
            if (!body(session)) return 1
            if (session.hasChanges && !dryRun) {
                session.save()
                out(buildJsonObject { put("saved", session.projectFile.path) }.toString())
            }
            return 0
        } catch (e: OpFailure) {
            err("skate: ${e.message}")
            return 1
        } finally {
            session.close()
        }
    }
}
