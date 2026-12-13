package com.pafoid.skate.mcp

import com.pafoid.skate.cli.CliException
import com.pafoid.skate.cli.SkateCliService
import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.QueryOps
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
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.TemplateRegistry
import java.io.File

private const val PROJECT = "Path to a .skateproject file or its folder"
private const val PROJECT_ARG = "project"
const val PROTOCOL_VERSION = "2024-11-05"
const val SERVER_NAME = "skate-mcp"
const val SERVER_VERSION = "0.1.0"

/** Reported to the client as a tool error, not a protocol error. */
class ToolException(message: String) : Exception(message)

/** Tools kept until the operation that replaces them exists, with the task that adds it. */
val LEGACY_TOOLS = mapOf(
    "create_project" to "EDT-176",
    "create_sample" to "EDT-176",
    "export_project" to "EDT-176",
    "run_scene" to "TLG-71",
)

/** The session's own tools, next to one tool per [EditorOperations] entry. */
val SESSION_TOOLS = listOf("project_open", "project_close", "undo", "redo", "save")

/** MCP tool name of an operation: its id with `.` as `_`. */
fun toolName(op: Operation<*>): String = op.id.replace('.', '_')

/**
 * One project at a time stays open in a headless [EditorSession] (`project_open`, or the `project` argument of any
 * operation tool), with undo and redo; edits stay in memory until `save`, as in the editor.
 */
class SkateMcpServer(
    private val service: SkateCliService = SkateCliService(out = {}),
    private val openSession: (File) -> EditorSession = ::headlessEditorSession,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var session: EditorSession? = null

    private class Tool(
        val name: String,
        val description: String,
        val properties: Map<String, JsonObject>,
        val required: List<String>,
        val handler: (JsonObject) -> JsonElement,
    )

    private fun prop(type: String, description: String) = buildJsonObject { put("type", type); put("description", description) }

    private fun strings(vararg pairs: Pair<String, String>) = pairs.associate { (k, d) -> k to prop("string", d) }

    private fun operationTool(op: Operation<*>) = Tool(
        toolName(op),
        "${op.description} [${op.kind.name.lowercase()}]",
        op.params.associate { it.name to prop(it.type.jsonType, it.doc) } +
            (PROJECT_ARG to prop("string", "$PROJECT; opened first when it is not the open project")),
        op.params.filter { it.required }.map { it.name },
    ) { a ->
        val current = sessionFor(a.optStr(PROJECT_ARG))
        when (val r = op.invoke(current, JsonObject(a - PROJECT_ARG))) {
            is OpResult.Ok -> r.data
            is OpResult.Failed -> throw ToolException(r.message)
        }
    }

    private val sessionTools = listOf(
        Tool("project_open", "Open a project for the operation tools; it stays open until project_close",
            strings("project" to PROJECT), listOf("project")) { a ->
            sessionFor(a.str("project"))
            sessionInfo()
        },
        Tool("project_close", "Close the open project; unsaved edits are refused unless discard is true",
            mapOf("discard" to prop("boolean", "Close even with unsaved edits")), emptyList()) { a ->
            val current = session ?: throw ToolException("No project is open")
            if (current.hasChanges && a["discard"]?.jsonPrimitive?.booleanOrNull != true) {
                throw ToolException("Unsaved edits: call save, or project_close with discard true")
            }
            val file = current.projectFile
            current.close()
            session = null
            buildJsonObject { put("closed", file.path) }
        },
        Tool("undo", "Undo the last edit of the open project", emptyMap(), emptyList()) {
            buildJsonObject { put("undone", requireSession().undo()); history() }
        },
        Tool("redo", "Redo the last undone edit of the open project", emptyMap(), emptyList()) {
            buildJsonObject { put("redone", requireSession().redo()); history() }
        },
        Tool("save", "Write the open project's scenes and project file", emptyMap(), emptyList()) {
            val current = requireSession()
            current.save()
            buildJsonObject { put("saved", current.projectFile.path) }
        },
    )

    private val legacyTools: List<Tool> = listOf(
        Tool("create_project", "Create a new Skate project from a template",
            strings(
                "name" to "Project name",
                "dir" to "Parent folder",
                "template" to "Template id: ${TemplateRegistry.ids().joinToString()} (default ${EmptyTemplate.ID})",
            ),
            listOf("name", "dir")) { a ->
            val template = a.optStr("template") ?: EmptyTemplate.ID
            if (TemplateRegistry.get(template) == null) throw ToolException("Unknown template '$template'")
            val file = service.createProject(a.str("name"), File(a.str("dir")), NewProjectSettings(template))
            buildJsonObject { put("project", file.path) }
        },
        Tool("create_sample", "Generate a sample project (${TemplateRegistry.sampleNames.keys.joinToString()})",
            strings("dir" to "Parent folder", "name" to "Sample name (default feature-showcase)"), listOf("dir")) { a ->
            val name = a.optStr("name") ?: "feature-showcase"
            if (name !in TemplateRegistry.sampleNames) throw ToolException("Unknown sample '$name'")
            val project = service.createSample(name, File(a.str("dir")))
            buildJsonObject { put("project", project.path) }
        },
        Tool("export_project", "Validate, pack and export a project's build output",
            strings("project" to PROJECT, "out" to "Output folder"), listOf("project", "out")) { a ->
            buildJsonObject { put("output", service.export(a.str("project"), File(a.str("out"))).path) }
        },
        Tool("run_scene", "Run a scene headless for N frames and return engine stats",
            strings("project" to PROJECT, "scene" to "Scene name (default scene if omitted)", "frames" to "Frames (default 60)"),
            listOf("project")) { a ->
            val s = service.run(a.str("project"), a.optStr("scene"), a.optStr("frames")?.toIntOrNull() ?: 60, 1f / 60f)
            buildJsonObject {
                put("scene", s.sceneName)
                put("frames", s.frames)
                put("simulatedSeconds", s.simulatedSeconds)
                put("wallMillis", s.wallMillis)
                put("gameObjects", s.gameObjects)
                put("components", s.components)
            }
        },
    )

    private val tools: List<Tool> = EditorOperations.all.map(::operationTool) + sessionTools + legacyTools

    private fun requireSession() = session ?: throw ToolException("No project is open: call project_open")

    private fun sessionFor(project: String?): EditorSession {
        if (project == null) return requireSession()
        val file = findProjectFile(File(project))
        session?.let { current ->
            if (current.projectFile == file) return current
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
            toolResult(json.encodeToString(JsonElement.serializer(), tool.handler(args)), isError = false)
        } catch (e: ToolException) {
            toolResult(e.message.orEmpty(), isError = true)
        } catch (e: CliException) {
            toolResult(e.message.orEmpty(), isError = true)
        } catch (e: OpFailure) {
            toolResult(e.message.orEmpty(), isError = true)
        } catch (e: Exception) {
            toolResult("${e::class.simpleName}: ${e.message}", isError = true)
        }
    }

    private fun toolResult(text: String, isError: Boolean) = buildJsonObject {
        putJsonArray("content") { add(buildJsonObject { put("type", "text"); put("text", text) }) }
        put("isError", isError)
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
