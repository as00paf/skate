package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.prefab.PrefabOverrideKey
import com.pafoid.skate.engine.ui.ShopWidget
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal class SceneFileIds(private val ids: SceneIds, private val change: IdChange, private val json: Json) {
    private val nameChange = ids.nameChange(change)
    private val needle = JsonPrimitive((nameChange ?: change).from).toString().drop(1).dropLast(1)

    fun renamed(text: String): String? {
        if (needle !in text) return null
        val root = json.parseToJsonElement(text)
        return walk(root).takeIf { it != root }?.let { json.encodeToString(JsonElement.serializer(), it) }
    }

    private fun walk(element: JsonElement): JsonElement = when (element) {
        is JsonArray -> JsonArray(element.map(::walk))
        is JsonObject -> walkObject(element)
        is JsonPrimitive -> element
    }

    private fun walkObject(node: JsonObject): JsonObject {
        val type = node.text("type")?.substringAfterLast('.')
        val fields = ids.fields[type].orEmpty()
        val names = nameChange?.takeIf { node.text("tag") == ShopWidget.NAME }
        return JsonObject(
            node.mapValues { (key, value) ->
                when {
                    key in fields -> renamedIn(value, ids.renaming(key, change))
                    key == "name" && names != null -> renamedIn(value, names::of)
                    key == "overrides" && type == PrefabInstance::class.simpleName && value is JsonObject ->
                        overrides(value)
                    else -> walk(value)
                }
            },
        )
    }

    private fun overrides(values: JsonObject) = JsonObject(
        values.entries.associate { (key, value) ->
            val (path, component, property) = PrefabOverrideKey.parse(key)
            val renamed = when {
                property in ids.fields[component.substringBefore('#')].orEmpty() ->
                    renamedIn(value, ids.renaming(property, change))
                component == PrefabOverrideKey.OBJECT && property == "name" ->
                    nameChange?.let { renamedIn(value, it::of) } ?: value
                else -> walk(value)
            }
            PrefabOverrideKey.of(renamedPath(path), component, property) to renamed
        },
    )

    private fun renamedPath(path: String): String {
        val names = nameChange ?: return path
        return path.split('/').joinToString("/") { segment ->
            if (segment.startsWith("${names.from}#")) names.to + segment.removePrefix(names.from) else segment
        }
    }

    private fun renamedIn(value: JsonElement, rename: (String) -> String): JsonElement = when (value) {
        is JsonArray -> JsonArray(value.map { renamedIn(it, rename) })
        is JsonObject -> JsonObject(value.entries.associate { (id, held) -> rename(id) to held })
        is JsonPrimitive -> if (value.isString) JsonPrimitive(rename(value.content)) else value
    }

    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
}
