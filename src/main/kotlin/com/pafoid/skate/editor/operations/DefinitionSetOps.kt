package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.serialization.lenientJson
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement

internal fun <T> definitionSetOperation(
    id: String,
    description: String,
    setName: String,
    serializer: KSerializer<T>,
    replace: (EditorSession, T) -> OpResult,
): Operation<JsonElement> = object : Operation<JsonElement>(
    id,
    description,
    OpKind.EDIT,
    listOf(OpParam("set", OpParamType.JSON, required = true, doc = "The whole $setName")),
) {
    override fun parse(args: OpArgs) = args.json("set") ?: throw OpFailure("Missing 'set'")

    override fun run(session: EditorSession, args: JsonElement): OpResult {
        val set = try {
            lenientJson.decodeFromJsonElement(serializer, args)
        } catch (e: IllegalArgumentException) {
            throw OpFailure("'set' is not a valid $setName: ${e.message}").apply { initCause(e) }
        }
        return replace(session, set)
    }
}
