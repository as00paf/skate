package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.ExportOps
import com.pafoid.skate.editor.operations.OpParamType
import com.pafoid.skate.editor.operations.PlayOps
import com.pafoid.skate.editor.operations.ScenarioOps
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.bool
import com.pafoid.skate.engine.assets.serialization.string
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

internal class CopyArguments(
    private val original: File,
    private val copy: File,
    private val lend: (String) -> Unit,
) {
    private val root = original.parentFile
    private val toCopy =
        PathSwap(listOf(root, root.canonicalFile), copy) { """(?<![\w.-])$it(?=[\\/,]|$)""" }

    fun map(id: String, args: JsonObject): JsonObject {
        outputsReadBy(id, args)?.let(lend)
        val paths = EditorOperations.find(id)?.params.orEmpty().filter { it.type == OpParamType.PATH }.map { it.name }
        return JsonObject(args.mapValues { (name, value) -> argument(value, name in paths, name == TIMELINE) })
    }

    fun outputsInProject(id: String, mapped: JsonObject): List<String> =
        EditorOperations.find(id)?.params.orEmpty()
            .filter { it.type == OpParamType.PATH && it.name in OUTPUT_OPTIONS }
            .mapNotNull { mapped.string(it.name)?.takeUnless { path -> it.name == OUTPUT_DIR && path.isBlank() } }
            .map(::inCopy).filter { it.startsWith(copy) }.map { it.relativeTo(copy).path }

    private fun outputsReadBy(id: String, args: JsonObject): String? {
        val plays = when (id) {
            PlayOps.play.id -> "build" !in args
            ScenarioOps.run.id -> args.bool("windowed") == true
            else -> false
        }
        return when {
            plays -> PLAY_DIR
            id == ExportOps.export.id || id == ExportOps.installAndroid.id -> ProjectLayout.BUILDS_DIR
            else -> null
        }
    }

    private fun argument(
        value: JsonElement,
        isPath: Boolean = false,
        isTimeline: Boolean = false,
    ): JsonElement = when (value) {
        is JsonObject -> JsonObject(value.mapValues { argument(it.value) })
        is JsonArray -> JsonArray(value.map { argument(it) })
        is JsonPrimitive -> if (value.isString) JsonPrimitive(argument(value.content, isPath, isTimeline)) else value
    }

    private fun argument(text: String, isPath: Boolean, isTimeline: Boolean): String {
        val mapped = fromWorkingDir(text, isPath, isTimeline) ?: toCopy.apply(text)
        val named = inCopy(mapped)
        if (named.startsWith(copy)) lend(named.relativeTo(copy).path)
        return mapped
    }

    private fun inCopy(path: String): File =
        File(path).let { if (it.isAbsolute) it else File(copy, path) }.normalize()

    private fun fromWorkingDir(text: String, isPath: Boolean, isTimeline: Boolean): String? {
        if (text.isBlank() || File(text).isAbsolute) return null
        val file = File(text).absoluteFile.normalize()
        val isProject = isPath && (file == root || file == original)
        val isFileBesideUser = file.isFile && file.startsWith(root) && (isTimeline || !File(root, text).exists())
        return if (isProject || isFileBesideUser) File(copy, file.relativeTo(root).path).path else null
    }

    companion object {
        const val PLAY_DIR = "${ProjectLayout.HIDDEN_DIR}/play"
        private const val TIMELINE = "input"
        private const val OUTPUT_DIR = "outputDir"
        private val OUTPUT_OPTIONS = setOf("out", OUTPUT_DIR)
    }
}
