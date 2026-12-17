package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.assets.save.SaveParticipant
import com.pafoid.skate.engine.assets.save.SaveSections
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.joml.Vector3f
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The scripts' `ctx.saves.data`: one map for the whole game, written into every save as the [SECTION] section and put
 * back when a save is read. Values keep their exact type through a save (an Int comes back an Int, a Float a Float).
 * A value of another type is left out of the save with a [warn]; an unreadable section loads as empty data.
 */
class ScriptSaveData(private val warn: (String) -> Unit = {}) : SaveParticipant {
    val values: MutableMap<String, Any?> = LinkedHashMap()

    private val loadedListeners = CopyOnWriteArrayList<() -> Unit>()

    /** [listener] runs after each [read] (a save slot was loaded). */
    fun onLoaded(listener: () -> Unit) {
        loadedListeners += listener
    }

    fun removeOnLoaded(listener: () -> Unit) {
        loadedListeners -= listener
    }

    /** A new Play run starts with no data. */
    fun clear() = values.clear()

    override fun write(save: SaveGame) {
        val codec = SaveDataCodec(warn)
        val encoded = JsonObject(
            values.mapNotNull { (key, value) -> codec.encode(value, key)?.let { key to it } }.toMap(),
        )
        save.put(SECTION, encoded.toString().toByteArray(Charsets.UTF_8))
    }

    override fun read(save: SaveGame) {
        values.clear()
        save[SECTION]?.let { bytes ->
            try {
                val saved = Json.parseToJsonElement(bytes.toString(Charsets.UTF_8)).jsonObject
                saved.forEach { (key, value) -> values[key] = SaveDataCodec.decode(value) }
            } catch (e: IllegalArgumentException) {
                values.clear()
                warn("The save's script data is unreadable and was not loaded: ${e.message}")
            }
        }
        loadedListeners.forEach { it() }
    }

    companion object {
        val SECTION = SaveSections.game("script-data")
    }
}

/**
 * JSON with type tags: booleans, strings and null as themselves, every other value as `{"tag": value}`. Floats and
 * doubles are written as text, so NaN and infinities survive.
 */
private class SaveDataCodec(private val warn: (String) -> Unit) {
    /** Null when [value] cannot be saved (warned, naming [path]). */
    fun encode(value: Any?, path: String): JsonElement? = when (value) {
        null -> JsonNull
        is Boolean -> JsonPrimitive(value)
        is String -> JsonPrimitive(value)
        is Int -> tagged(INT, JsonPrimitive(value))
        is Long -> tagged(LONG, JsonPrimitive(value))
        is Float -> tagged(FLOAT, JsonPrimitive(value.toString()))
        is Double -> tagged(DOUBLE, JsonPrimitive(value.toString()))
        is Vector3f -> tagged(VECTOR3, JsonArray(listOf(value.x, value.y, value.z).map { JsonPrimitive("$it") }))
        is List<*> -> all(value.mapIndexed { i, item -> encode(item, "$path[$i]") }, path)
            ?.let { tagged(LIST, JsonArray(it)) }
        is Map<*, *> -> encodeMap(value, path)
        else -> unsupported(path, value)
    }

    private fun encodeMap(map: Map<*, *>, path: String): JsonElement? {
        if (map.keys.any { it !is String }) return unsupported(path, map)
        val keys = map.keys.map { it as String }
        return all(keys.map { encode(map[it], "$path.$it") }, path)
            ?.let { items -> tagged(MAP, JsonObject(keys.zip(items).toMap())) }
    }

    /** A collection with an unsaveable item is left out whole, so it never loads back with items missing. */
    private fun all(items: List<JsonElement?>, path: String): List<JsonElement>? {
        if (items.all { it != null }) return items.filterNotNull()
        warn("Save data '$path' was left out of the save: it holds a value saves cannot keep")
        return null
    }

    private fun unsupported(path: String, value: Any): JsonElement? {
        warn("Save data '$path' is a ${value.javaClass.simpleName}, which saves cannot keep; it was left out")
        return null
    }

    companion object {
        private const val INT = "i"
        private const val LONG = "l"
        private const val FLOAT = "f"
        private const val DOUBLE = "d"
        private const val VECTOR3 = "v3"
        private const val LIST = "list"
        private const val MAP = "map"

        private fun tagged(tag: String, value: JsonElement) = JsonObject(mapOf(tag to value))

        /** Throws [IllegalArgumentException] for anything [encode] does not write. */
        fun decode(element: JsonElement): Any? = when (element) {
            is JsonNull -> null
            is JsonPrimitive -> if (element.isString) element.content else element.booleanOrNull ?: bad(element)
            is JsonArray -> bad(element)
            is JsonObject -> element.entries.singleOrNull()
                ?.let { (tag, value) -> decodeTagged(tag, value) }
                ?: bad(element)
        }

        private fun decodeTagged(tag: String, value: JsonElement): Any = when (tag) {
            INT -> value.jsonPrimitive.content.toInt()
            LONG -> value.jsonPrimitive.content.toLong()
            FLOAT -> value.jsonPrimitive.content.toFloat()
            DOUBLE -> value.jsonPrimitive.content.toDouble()
            VECTOR3 -> vector(value.jsonArray.map { it.jsonPrimitive.content.toFloat() })
            LIST -> value.jsonArray.map(::decode)
            MAP -> value.jsonObject.mapValuesTo(LinkedHashMap()) { (_, item) -> decode(item) }
            else -> bad(value)
        }

        private fun vector(xyz: List<Float>): Vector3f {
            require(xyz.size == 3) { "a vector needs 3 numbers, not $xyz" }
            return Vector3f(xyz[0], xyz[1], xyz[2])
        }

        private fun bad(element: JsonElement): Nothing = throw IllegalArgumentException("unexpected value $element")
    }
}
