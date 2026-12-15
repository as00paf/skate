package com.pafoid.skate.engine.assets.serialization

import com.pafoid.skate.engine.ecs.components.Component
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonUnquotedLiteral
import kotlinx.serialization.json.contentOrNull

/**
 * A saved component whose `type` no class is registered for (project code failed to compile, or a class was renamed).
 * It keeps [rawJson] (every field except the type) and saves it back unchanged; no system queries it.
 */
class MissingComponent(val typeName: String, val rawJson: JsonObject) : Component() {
    init {
        enabled = false
        name = (rawJson["name"] as? JsonPrimitive)?.contentOrNull ?: typeName.substringAfterLast('.')
    }
}

internal class MissingComponentSerializer(private val typeName: String) : KSerializer<MissingComponent> {
    // The JSON encoder writes the descriptor's serial name as the class discriminator, so it must be the original type.
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor(typeName)

    override fun serialize(encoder: Encoder, value: MissingComponent) {
        val json = encoder as? JsonEncoder ?: throw SerializationException("$typeName: JSON only")
        json.encodeJsonElement(verbatim(value.rawJson))
    }

    override fun deserialize(decoder: Decoder): MissingComponent {
        val json = decoder as? JsonDecoder ?: throw SerializationException("$typeName: JSON only")
        val fields = (json.decodeJsonElement() as JsonObject).filterKeys { it != CLASS_DISCRIMINATOR }
        return MissingComponent(typeName, JsonObject(fields))
    }
}

private const val CLASS_DISCRIMINATOR = "type"

// The encoder rewrites number literals through Double (1.50 becomes 1.5); unquoted literals keep the saved text.
@OptIn(ExperimentalSerializationApi::class)
private fun verbatim(element: JsonElement): JsonElement = when (element) {
    is JsonObject -> JsonObject(element.mapValues { verbatim(it.value) })
    is JsonArray -> JsonArray(element.map(::verbatim))
    JsonNull -> element
    is JsonPrimitive -> if (element.isString) element else JsonUnquotedLiteral(element.content)
}

internal fun missingComponentDeserializer(typeName: String?): DeserializationStrategy<Component>? =
    typeName?.let(::MissingComponentSerializer)

@Suppress("UNCHECKED_CAST")
internal fun missingComponentSerializer(value: Component) =
    (value as? MissingComponent)?.let { MissingComponentSerializer(it.typeName) as KSerializer<Component> }
