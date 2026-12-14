package com.pafoid.skate.engine.gameplay

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject

/** A file is a [LocomotionConfig] or a game config with one in its `onFoot` section; saving keeps the rest of the file. */
object LocomotionPresets {

    const val SECTION = "onFoot"

    fun read(text: String): LocomotionConfig? = runCatching {
        val root = CharacterConfigs.json.parseToJsonElement(text).jsonObject
        val section = root[SECTION] as? JsonObject ?: root
        CharacterConfigs.json.decodeFromJsonElement(LocomotionConfig.serializer(), section)
    }.getOrNull()

    /** An [existing] text that does not parse is replaced. */
    fun write(existing: String?, config: LocomotionConfig): String {
        val encoded = CharacterConfigs.json.encodeToJsonElement(LocomotionConfig.serializer(), config)
        val root = existing?.let { runCatching { CharacterConfigs.json.parseToJsonElement(it).jsonObject }.getOrNull() }
        val out = if (root != null && root[SECTION] is JsonObject) {
            buildJsonObject { root.forEach { (k, v) -> put(k, if (k == SECTION) encoded else v) } }
        } else encoded
        return CharacterConfigs.json.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), out)
    }
}
