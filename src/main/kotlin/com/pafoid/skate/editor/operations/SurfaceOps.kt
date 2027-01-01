package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.SaveSurfaceCommand
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.surface.ProjectSurfaces
import com.pafoid.skate.engine.assets.surface.SurfaceAsset
import com.pafoid.skate.engine.audio.SurfaceSoundKind
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File

object SurfaceOps {
    private const val SOUNDS = "sounds"
    private const val ID = "id"

    @OptIn(ExperimentalSerializationApi::class)
    private val FIELDS = SurfaceAsset.serializer().descriptor.let { type ->
        (0 until type.elementsCount).map(type::getElementName) - setOf("version", ID)
    }

    data class SurfaceEdit(val id: String, val fields: JsonObject)

    val saveSurface = object : Operation<SurfaceEdit>(
        "asset.saveSurface",
        "Creates a ground surface (Assets/Data/${SurfaceAsset.FOLDER}/<id>.${SurfaceAsset.EXTENSION}), or changes " +
            "the given fields of the project's file with that id. The id of a built-in surface (snow, asphalt...) " +
            "changes that surface in this project",
        OpKind.EDIT,
        listOf(
            OpParam(ID, OpParamType.STRING, required = true, doc = "Lowercase letters, digits and _"),
            OpParam(
                "fields", OpParamType.JSON, required = false,
                doc = "Any of ${FIELDS.joinToString()}; null takes a field out of the file. base: the surface whose " +
                    "values and sounds it starts from (default: the built-in with its id, else concrete). " +
                    "$SOUNDS: {kind: [clips]}, kinds ${SurfaceSoundKind.entries.joinToString { it.suffix }}, clips " +
                    "as Assets/Sounds/x.wav or engine: references; [] is silent, a kind left out keeps its sounds",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): SurfaceEdit {
            val fields = args.json("fields") ?: JsonObject(emptyMap())
            if (fields !is JsonObject) throw OpFailure("'fields' must be an object")
            val unknown = fields.keys - FIELDS.toSet()
            if (unknown.isNotEmpty()) throw OpFailure("Unknown fields $unknown: use ${FIELDS.joinToString()}")
            return SurfaceEdit(args.string(ID), fields)
        }

        override fun run(session: EditorSession, args: SurfaceEdit): OpResult {
            val dir = session.projectFile.parentFile
            val paths = session.engine.assetsManager.paths
            val existing = surfaceFile(dir, args.id)
            val folder = File(ProjectLayout.typeDir(dir, AssetFolder.DATA), SurfaceAsset.FOLDER)
            val file = existing ?: File(folder, "${args.id}.${SurfaceAsset.EXTENSION}")
            if (existing == null && file.exists()) throw OpFailure("$file is not the file of surface \"${args.id}\"")
            val saved = existing?.let { Json.parseToJsonElement(it.readText()).jsonObject } ?: JsonObject(emptyMap())
            val surface = checked(merged(saved, args))
            missingClips(surface, paths).takeIf { it.isNotEmpty() }?.let { throw OpFailure("Sounds not found: $it") }
            val text = SurfaceAsset.encode(surface) + "\n"
            val changed = existing == null || SurfaceAsset.decode(existing.readText()) != surface
            if (changed) session.execute(SaveSurfaceCommand(file, text) { ProjectSurfaces.reload(paths) })
            return OpResult.Ok(
                buildJsonObject {
                    put("changed", changed)
                    put("file", AssetOps.relativePath(file, dir))
                },
            )
        }
    }

    val all: List<Operation<*>> = listOf(saveSurface)

    private fun merged(saved: JsonObject, edit: SurfaceEdit): JsonObject {
        val sounds = merged(saved[SOUNDS] as? JsonObject, edit.fields[SOUNDS])
        val fields = saved + edit.fields + (SOUNDS to sounds) + (ID to JsonPrimitive(edit.id))
        return JsonObject(fields.filterValues { it !is JsonNull })
    }

    private fun merged(saved: JsonObject?, edited: JsonElement?): JsonElement = when (edited) {
        null -> saved ?: JsonNull
        is JsonObject -> JsonObject((saved.orEmpty() + edited).filterValues { it !is JsonNull })
        else -> edited
    }

    private fun checked(json: JsonObject): SurfaceAsset =
        runCatching { SurfaceAsset.decode(json.toString()).also { it.toSurface() } }
            .getOrElse { throw OpFailure(it.message.orEmpty()) }

    private fun missingClips(surface: SurfaceAsset, paths: AssetPaths): List<String> =
        surface.sounds.orEmpty().values.flatten().filter { it.isNotBlank() && !File(paths.localPath(it)).isFile }

    private fun surfaceFile(projectDir: File, id: String): File? =
        ProjectLayout.assetsDir(projectDir).walkTopDown()
            .onEnter { !it.name.startsWith(".") }
            .filter { it.isFile && it.extension.equals(SurfaceAsset.EXTENSION, ignoreCase = true) }
            .sortedBy { it.relativeTo(projectDir).invariantSeparatorsPath }
            .firstOrNull { file -> runCatching { SurfaceAsset.decode(file.readText()).id }.getOrNull() == id }
}
