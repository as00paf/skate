package com.pafoid.skate.engine.physics3d.destruction

import com.pafoid.skate.engine.assets.serialization.Vector3fSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.contextual

/**
 * Reads and writes the `.skfracture` JSON (PHY-29 §6.1). The asset pipeline (registry, packing, hot reload) calls
 * these; a file from a newer engine is refused instead of read wrongly.
 */
object FractureFormat {
    private val json = Json {
        serializersModule = SerializersModule { contextual(Vector3fSerializer) }
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(data: FractureData): String = json.encodeToString(FractureData.serializer(), data)

    /** The fracture data in [text]; throws [IllegalArgumentException] for a newer version or a malformed file. */
    fun decode(text: String): FractureData {
        val data = try {
            json.decodeFromString(FractureData.serializer(), text)
        } catch (e: SerializationException) {
            throw IllegalArgumentException("Malformed .${FractureData.EXTENSION}: ${e.message}", e)
        }
        require(data.version <= FractureData.VERSION) {
            "This .${FractureData.EXTENSION} is version ${data.version}; this engine reads up to ${FractureData.VERSION}"
        }
        return data
    }
}
