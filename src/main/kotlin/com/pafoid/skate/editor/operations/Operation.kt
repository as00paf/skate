package com.pafoid.skate.editor.operations

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.io.File

abstract class Operation<A>(
    val id: String,
    val description: String,
    val kind: OpKind,
    val params: List<OpParam> = emptyList(),
    val needsDisplay: Boolean = false,
) {
    val area: String get() = id.substringBefore('.')

    val toolName: String get() = id.replace('.', '_')

    abstract fun parse(args: OpArgs): A

    abstract fun run(session: EditorSession, args: A): OpResult

    fun invoke(session: EditorSession, args: JsonObject): OpResult = try {
        run(session, parse(OpArgs(id, params, args)))
    } catch (e: OpFailure) {
        OpResult.Failed(e.message.orEmpty())
    } catch (e: Exception) {
        OpResult.Failed("${e::class.simpleName}: ${e.message}")
    }
}

enum class OpKind {
    QUERY,
    EDIT,
    FILE,
    ASYNC,
}

enum class OpParamType(val jsonType: String) {
    STRING("string"),
    INT("integer"),
    FLOAT("number"),
    BOOL("boolean"),
    JSON("object"),
    PATH("string"),

    ENTITY("string"),

    COMPONENT("string"),
}

data class OpParam(val name: String, val type: OpParamType, val required: Boolean, val doc: String)

sealed interface OpResult {
    data class Ok(
        val data: JsonElement = JsonNull,
        val attachments: List<OpAttachment> = emptyList(),
        val hasErrors: Boolean = false,
    ) : OpResult
    data class Failed(val message: String) : OpResult
}

data class OpAttachment(val file: File, val mimeType: String) {
    companion object {
        const val PNG = "image/png"
    }
}

class OpFailure(message: String, val errorTitleKey: String? = null) : Exception(message)

class OpArgs(private val operation: String, params: List<OpParam>, private val values: JsonObject) {
    private val types = params.associate { it.name to it.type }

    init {
        values.keys.firstOrNull { it !in types }?.let { throw OpFailure("Unknown argument '$it' for $operation") }
        params.firstOrNull { it.required && values[it.name].isMissing() }?.let { throw OpFailure("$operation requires '${it.name}'") }
    }

    private fun JsonElement?.isMissing() = this == null || this is JsonNull

    private fun primitive(name: String): JsonPrimitive? {
        val value = values[name]
        if (value.isMissing()) return null
        return value as? JsonPrimitive ?: throw OpFailure("'$name' must be a ${types[name]?.jsonType}")
    }

    fun string(name: String): String = optString(name) ?: throw OpFailure("$operation requires '$name'")

    fun optString(name: String): String? = primitive(name)?.contentOrNull

    fun int(name: String, default: Int): Int = primitive(name)?.let {
        it.intOrNull ?: it.contentOrNull?.toIntOrNull() ?: throw OpFailure("'$name' must be an integer")
    } ?: default

    fun float(name: String, default: Float): Float = primitive(name)?.let {
        it.doubleOrNull?.toFloat() ?: throw OpFailure("'$name' must be a number")
    } ?: default

    fun bool(name: String, default: Boolean): Boolean = primitive(name)?.let {
        it.booleanOrNull ?: throw OpFailure("'$name' must be true or false")
    } ?: default

    fun optBool(name: String): Boolean? = primitive(name)?.let {
        it.booleanOrNull ?: throw OpFailure("'$name' must be true or false")
    }

    fun json(name: String): JsonElement? = values[name]?.takeUnless { it is JsonNull }
}
