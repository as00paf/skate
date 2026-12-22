package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.assets.serialization.engineJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject

/** A file is a [LocomotionConfig] or a game config with one in its `onFoot` section; saving keeps the rest of the file. */
object LocomotionPresets {

    const val SECTION = "onFoot"

    fun read(text: String): LocomotionConfig? = runCatching {
        val root = engineJson.parseToJsonElement(text).jsonObject
        val section = root[SECTION] as? JsonObject ?: root
        engineJson.decodeFromJsonElement(LocomotionConfig.serializer(), section)
    }.getOrNull()

    /** An [existing] text that does not parse is replaced. */
    fun write(existing: String?, config: LocomotionConfig): String {
        val encoded = engineJson.encodeToJsonElement(LocomotionConfig.serializer(), config)
        val root = existing?.let { runCatching { engineJson.parseToJsonElement(it).jsonObject }.getOrNull() }
        val out = if (root != null && root[SECTION] is JsonObject) {
            buildJsonObject { root.forEach { (k, v) -> put(k, if (k == SECTION) encoded else v) } }
        } else encoded
        return engineJson.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), out)
    }
}
