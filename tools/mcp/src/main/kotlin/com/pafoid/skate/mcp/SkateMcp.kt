package com.pafoid.skate.mcp

import com.pafoid.skate.editor.capture.CaptureImages
import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.OpAttachment
import com.pafoid.skate.editor.operations.OperationDocs
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.QueryOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.editor.operations.findProjectFile
import com.pafoid.skate.editor.operations.headlessEditorSession
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.util.Base64

private const val PROJECT = "Path to a .skateproject file or its folder"
private const val PROJECT_ARG = "project"
const val PROTOCOL_VERSION = "2024-11-05"
const val SERVER_NAME = "skate-mcp"
const val SERVER_VERSION = "0.1.0"

/** Larger images are sent to the client as a downscaled preview. */
const val MAX_IMAGE_BYTES = 1_000_000

/** Reported to the client as a tool error, not a protocol error. */
class ToolException(message: String) : Exception(message)

/** The session's own tools, next to one tool per [EditorOperations] entry. */
val SESSION_TOOLS = listOf("project_open", "project_close", "undo", "redo", "save")

fun toolName(op: Operation<*>): String = op.toolName

/**
 * One project at a time stays open in a headless [EditorSession] (`project_open`, or the `project` argument of any
 * operation tool), with undo and redo; edits stay in memory until `save`, as in the editor. With no project open, the
 * operation tools run on a session with none ([newSession]), where `project_create` and `project_load` open one.
 */
class SkateMcpServer(
    private val openSession: (File) -> EditorSession = { headlessEditorSession(it) },
    private val newSession: () -> EditorSession = { emptyHeadlessEditorSession() },
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var session: EditorSession? = null

    private class Tool(
        val name: String,
        val description: String,
        val properties: Map<String, JsonObject>,
        val required: List<String>,
        val call: (JsonObject) -> ToolOutput,
    )

    /** A tool whose result is JSON only. */
    private fun jsonTool(name: String, description: String, properties: Map<String, JsonObject>, required: List<String>, handler: (JsonObject) -> JsonElement) =
        Tool(name, description, properties, required) { ToolOutput(handler(it)) }

    /** A tool's JSON result, the images it shows (sent as image content) and whether it reports errors. */
    private class ToolOutput(val data: JsonElement, val images: List<OpAttachment> = emptyList(), val isError: Boolean = false)

    private fun prop(type: String, description: String) = buildJsonObject { put("type", type); put("description", description) }

    private fun strings(vararg pairs: Pair<String, String>) = pairs.associate { (k, d) -> k to prop("string", d) }

    private fun operationTool(op: Operation<*>) = Tool(
        toolName(op),
        "${op.description} [${OperationDocs.kind(op)}]",
        op.params.associate { it.name to prop(it.type.jsonType, it.doc) } +
            (PROJECT_ARG to prop("string", "$PROJECT; opened first when it is not the open project")),
        op.params.filter { it.required }.map { it.name },
    ) { a ->
        val current = a.optStr(PROJECT_ARG)?.let(::sessionFor) ?: session ?: newSession().also { session = it }
        // Pixel operations draw on the session's render host, whose own render thread holds the GL context.
        when (val r = op.invoke(current, JsonObject(a - PROJECT_ARG))) {
            is OpResult.Ok -> ToolOutput(r.data, r.attachments, r.hasErrors)
            is OpResult.Failed -> throw ToolException(r.message)
        }
    }

    private val sessionTools = listOf(
        jsonTool("project_open", "Open a project for the operation tools; it stays open until project_close",
            strings("project" to PROJECT), listOf("project")) { a ->
            sessionFor(a.str("project"))
            sessionInfo()
        },
        jsonTool("project_close", "Close the open project; unsaved edits are refused unless discard is true",
            mapOf("discard" to prop("boolean", "Close even with unsaved edits")), emptyList()) { a ->
            val current = session?.takeIf { it.projects.hasProject() } ?: throw ToolException("No project is open")
            if (current.hasChanges && a["discard"]?.jsonPrimitive?.booleanOrNull != true) {
                throw ToolException("Unsaved edits: call save, or project_close with discard true")
            }
            val file = current.projectFile
            current.close()
            session = null
            buildJsonObject { put("closed", file.path) }
        },
        jsonTool("undo", "Undo the last edit of the open project", emptyMap(), emptyList()) {
            buildJsonObject { put("undone", requireSession().undo()); history() }
        },
        jsonTool("redo", "Redo the last undone edit of the open project", emptyMap(), emptyList()) {
            buildJsonObject { put("redone", requireSession().redo()); history() }
        },
        jsonTool("save", "Write the open project's scenes and project file", emptyMap(), emptyList()) {
            val current = requireSession()
            current.save()
            buildJsonObject { put("saved", current.projectFile.path) }
        },
    )

    private val tools: List<Tool> = EditorOperations.all.map(::operationTool) + sessionTools

    private fun requireSession() = session?.takeIf { it.projects.hasProject() } ?: throw ToolException("No project is open: call project_open")

    private fun sessionFor(project: String): EditorSession {
        val file = findProjectFile(File(project))
        session?.let { current ->
            if (current.projects.hasProject() && current.projectFile == file) return current
            if (current.hasChanges) throw ToolException("${current.projectFile.name} has unsaved edits: call save or project_close first")
            current.close()
            session = null
        }
        return openSession(file).also { session = it }
    }

    private fun sessionInfo(): JsonElement = when (val r = QueryOps.projectInfo.invoke(requireSession(), JsonObject(emptyMap()))) {
        is OpResult.Ok -> r.data
        is OpResult.Failed -> throw ToolException(r.message)
    }

    private fun JsonObjectBuilder.history() {
        val undoRedo = requireSession().undoRedo
        put("undoCount", undoRedo.getUndoCount())
        put("redoCount", undoRedo.getRedoCount())
    }

    private fun JsonObject.optStr(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.str(key: String): String = optStr(key) ?: throw ToolException("Missing argument '$key'")

    /** Null for notifications. */
    fun handle(line: String): String? {
        val request = try {
            json.parseToJsonElement(line).jsonObject
        } catch (e: Exception) {
            return error(JsonNull, -32700, "Parse error")
        }
        val id = request["id"]
        val method = request["method"]?.jsonPrimitive?.contentOrNull ?: return error(id ?: JsonNull, -32600, "Invalid request")
        if (id == null) return null // notification (e.g. notifications/initialized)
        val params = request["params"] as? JsonObject ?: JsonObject(emptyMap())
        return try {
            result(id, when (method) {
                "initialize" -> buildJsonObject {
                    put("protocolVersion", PROTOCOL_VERSION)
                    putJsonObject("capabilities") { putJsonObject("tools") {} }
                    putJsonObject("serverInfo") { put("name", SERVER_NAME); put("version", SERVER_VERSION) }
                }
                "ping" -> JsonObject(emptyMap())
                "tools/list" -> buildJsonObject { put("tools", toolList()) }
                "tools/call" -> callTool(params)
                else -> return error(id, -32601, "Method not found: $method")
            })
        } catch (e: ToolException) {
            error(id, -32602, e.message.orEmpty())
        }
    }

    private fun toolList() = buildJsonArray {
        tools.forEach { t ->
            add(buildJsonObject {
                put("name", t.name)
                put("description", t.description)
                putJsonObject("inputSchema") {
                    put("type", "object")
                    put("properties", JsonObject(t.properties))
                    putJsonArray("required") { t.required.forEach { add(JsonPrimitive(it)) } }
                }
            })
        }
    }

    private fun callTool(params: JsonObject): JsonElement {
        val name = params["name"]?.jsonPrimitive?.contentOrNull ?: throw ToolException("Missing tool name")
        val tool = tools.firstOrNull { it.name == name } ?: throw ToolException("Unknown tool '$name'")
        val args = params["arguments"] as? JsonObject ?: JsonObject(emptyMap())
        return try {
            val output = tool.call(args)
            toolResult(json.encodeToString(JsonElement.serializer(), output.data), output.isError, output.images)
        } catch (e: ToolException) {
            toolResult(e.message.orEmpty(), isError = true)
        } catch (e: OpFailure) {
            toolResult(e.message.orEmpty(), isError = true)
        } catch (e: Exception) {
            toolResult("${e::class.simpleName}: ${e.message}", isError = true)
        }
    }

    private fun toolResult(text: String, isError: Boolean, images: List<OpAttachment> = emptyList()) = buildJsonObject {
        putJsonArray("content") {
            add(buildJsonObject { put("type", "text"); put("text", text) })
            images.filter { it.mimeType.startsWith("image/") && it.file.isFile }.forEach { add(imageContent(it)) }
        }
        put("isError", isError)
    }

    /** MCP image content; a PNG over [MAX_IMAGE_BYTES] is sent as a downscaled preview (the file stays full size). */
    private fun imageContent(image: OpAttachment) = buildJsonObject {
        val bytes = image.file.readBytes()
        val png = image.mimeType == OpAttachment.PNG
        put("type", "image")
        put("data", Base64.getEncoder().encodeToString(if (png) CaptureImages.preview(bytes, MAX_IMAGE_BYTES) else bytes))
        put("mimeType", image.mimeType)
    }

    private fun result(id: JsonElement, result: JsonElement) = json.encodeToString(JsonElement.serializer(),
        buildJsonObject { put("jsonrpc", "2.0"); put("id", id); put("result", result) })

    private fun error(id: JsonElement, code: Int, message: String) = json.encodeToString(JsonElement.serializer(),
        buildJsonObject {
            put("jsonrpc", "2.0"); put("id", id)
            putJsonObject("error") { put("code", code); put("message", message) }
        })
}

fun main() {
    val server = SkateMcpServer()
    // stdout carries protocol messages only; engine logging must not pollute it
    val protocolOut = System.out
    System.setOut(System.err)
    generateSequence(::readlnOrNull).filter { it.isNotBlank() }.forEach { line ->
        server.handle(line)?.let { protocolOut.println(it); protocolOut.flush() }
    }
}
