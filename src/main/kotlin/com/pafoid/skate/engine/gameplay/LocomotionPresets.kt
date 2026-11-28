package com.pafoid.skate.engine.gameplay

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject

/**
 * `*.character.json` files as on-foot presets (GPL-40c). A file is either a [LocomotionConfig] itself or a game
 * config holding one in its `onFoot` section (the skater's `SkateControllerConfig`); both load, and saving writes
 * back into the same place so the rest of a game config is kept. Pure: text in, text out.
 */
object LocomotionPresets {

    const val SECTION = "onFoot"

    /** The on-foot preset in [text]; null when it does not parse. */
    fun read(text: String): LocomotionConfig? = runCatching {
        val root = CharacterConfigs.json.parseToJsonElement(text).jsonObject
        val section = root[SECTION] as? JsonObject ?: root
        CharacterConfigs.json.decodeFromJsonElement(LocomotionConfig.serializer(), section)
    }.getOrNull()

    /**
     * The text to save [config] as: replaces the `onFoot` section of [existing] when it has one, else the whole file.
     * An [existing] text that does not parse is replaced.
     */
    fun write(existing: String?, config: LocomotionConfig): String {
        val encoded = CharacterConfigs.json.encodeToJsonElement(LocomotionConfig.serializer(), config)
        val root = existing?.let { runCatching { CharacterConfigs.json.parseToJsonElement(it).jsonObject }.getOrNull() }
        val out = if (root != null && root[SECTION] is JsonObject) {
            buildJsonObject { root.forEach { (k, v) -> put(k, if (k == SECTION) encoded else v) } }
        } else encoded
        return CharacterConfigs.json.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), out)
    }
}
