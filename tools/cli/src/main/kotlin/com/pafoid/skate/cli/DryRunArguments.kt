package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.OpParamType
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

internal class DryRunArguments(
    private val original: File,
    private val copy: File,
    private val lend: (String) -> Unit,
) {
    private val root = original.parentFile
    private val toCopy =
        PathSwap(listOf(root, root.canonicalFile), copy) { """(?<![\w.-])$it(?=[\\/,]|$)""" }

    fun map(id: String, args: JsonObject): JsonObject {
        val paths = EditorOperations.find(id)?.params.orEmpty().filter { it.type == OpParamType.PATH }.map { it.name }
        return JsonObject(args.mapValues { (name, value) -> argument(value, isPath = name in paths) })
    }

    private fun argument(value: JsonElement, isPath: Boolean = false): JsonElement = when (value) {
        is JsonObject -> JsonObject(value.mapValues { argument(it.value) })
        is JsonArray -> JsonArray(value.map { argument(it) })
        is JsonPrimitive -> if (value.isString) JsonPrimitive(argument(value.content, isPath)) else value
    }

    private fun argument(text: String, isPath: Boolean): String {
        val mapped = fromWorkingDir(text, isPath) ?: toCopy.apply(text)
        val named = File(mapped).let { if (it.isAbsolute) it else File(copy, mapped) }.normalize()
        if (named.startsWith(copy)) lend(named.relativeTo(copy).path)
        return mapped
    }

    private fun fromWorkingDir(text: String, isPath: Boolean): String? {
        if (text.isBlank() || File(text).isAbsolute) return null
        val file = File(text).absoluteFile.normalize()
        val isProject = isPath && (file == root || file == original)
        val isFileBesideUser = file.isFile && file.startsWith(root) && !File(root, text).exists()
        return if (isProject || isFileBesideUser) File(copy, file.relativeTo(root).path).path else null
    }
}
