package com.pafoid.skate.editor.operations

import com.pafoid.skate.templates.AiKitUpdater
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** The project AI kit (docs/design/CLI-5.md): the CLI's `skate ai update`, the editor's Project > Update AI files. */
object ProjectAiFilesOps {
    val update = object : Operation<Boolean>(
        "project.updateAiFiles",
        "Updates the project's AI files (AGENTS.md, skills, agents, MCP config) to this engine's kit; files you changed are kept, with the new version beside each as a .new file",
        OpKind.FILE,
        listOf(OpParam("force", OpParamType.BOOL, required = false, doc = "Overwrite files you changed too (default false)")),
    ) {
        override fun parse(args: OpArgs) = args.bool("force", false)

        override fun run(session: EditorSession, args: Boolean): OpResult {
            val dir = session.projects.getProjectDirectory() ?: throw OpFailure("No project is open")
            val report = AiKitUpdater.update(dir, session.project.name, force = args)
            return OpResult.Ok(buildJsonObject {
                put("engineVersion", report.engineVersion)
                put("previousEngineVersion", report.previousEngineVersion)
                putStrings("written", report.written)
                putStrings("kept", report.kept)
                putStrings("newFiles", report.newFiles)
                putStrings("deleted", report.deleted)
                put("unchanged", report.unchanged.size)
            })
        }
    }

    private fun JsonObjectBuilder.putStrings(key: String, values: List<String>) {
        putJsonArray(key) { values.forEach { add(JsonPrimitive(it)) } }
    }

    val all: List<Operation<*>> = listOf(update)
}
