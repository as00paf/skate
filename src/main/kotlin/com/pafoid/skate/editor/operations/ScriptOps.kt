package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.objects.EditScriptPropertiesCommand
import com.pafoid.skate.editor.commands.objects.SetScriptPathCommand
import com.pafoid.skate.editor.commands.project.SaveScriptCommand
import com.pafoid.skate.editor.operations.OpTargets.ENTITY
import com.pafoid.skate.editor.operations.OpTargets.SCENE
import com.pafoid.skate.editor.operations.OpTargets.changed
import com.pafoid.skate.editor.operations.OpTargets.componentRef
import com.pafoid.skate.editor.operations.OpTargets.projectFile
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

/** The script editor and the Script inspector. */
object ScriptOps {
    data class Save(val file: Ref<File>, val text: String)

    val save = object : Operation<Save>(
        "script.save", "Writes a script file (creates it and its folders when missing)", OpKind.EDIT,
        listOf(
            OpParam("path", OpParamType.PATH, required = true, doc = "Script file, absolute or relative to the project folder"),
            OpParam("text", OpParamType.STRING, required = true, doc = "The whole script source"),
        ),
    ) {
        override fun parse(args: OpArgs): Save {
            val path = args.string("path")
            return Save(Ref { projectFile(it, path) }, args.string("text"))
        }
        override fun run(session: EditorSession, args: Save): OpResult {
            session.execute(SaveScriptCommand(args.file.resolve(session), args.text))
            return changed(true)
        }
    }

    data class SetPath(val script: Ref<ScriptComponent>, val path: String)

    val setPath = object : Operation<SetPath>(
        "script.setPath", "The script file a Script component runs", OpKind.EDIT,
        listOf(SCENE, ENTITY, OpParam("path", OpParamType.PATH, required = true, doc = "Script asset path; empty clears it")),
    ) {
        override fun parse(args: OpArgs) = SetPath(componentRef(args), args.optString("path").orEmpty())
        override fun run(session: EditorSession, args: SetPath): OpResult {
            val command = SetScriptPathCommand(args.script.resolve(session), args.path)
            if (command.isNoOp) return changed(false)
            session.execute(command)
            return changed(true)
        }
    }

    data class Properties(val script: Ref<ScriptComponent>, val properties: Map<String, String>)

    val editProperties = object : Operation<Properties>(
        "script.editProperties", "A Script component's parameters (the whole set; values are strings)", OpKind.EDIT,
        listOf(SCENE, ENTITY, OpParam("properties", OpParamType.JSON, required = true, doc = "{\"name\": \"value\", ...}")),
    ) {
        override fun parse(args: OpArgs): Properties {
            val json = args.json("properties") as? JsonObject ?: throw OpFailure("'properties' must be an object")
            val values = json.mapValues { (k, v) -> (v as? JsonPrimitive)?.content ?: throw OpFailure("'properties.$k' must be a string, number or boolean") }
            return Properties(componentRef(args), values)
        }
        override fun run(session: EditorSession, args: Properties): OpResult {
            val command = EditScriptPropertiesCommand(args.script.resolve(session), args.properties)
            if (command.isNoOp) return changed(false)
            session.execute(command)
            return changed(true)
        }
    }

    val all: List<Operation<*>> = listOf(save, setPath, editProperties)
}
