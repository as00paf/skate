package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import org.joml.Vector3f
import java.util.concurrent.ConcurrentHashMap

/** The value types a script data component field can hold; a field's kind comes from its default value. */
enum class ScriptFieldKind {
    /** Stored as a `Double` (script numbers are doubles in Lua and JavaScript). */
    NUMBER,
    BOOL,
    STRING,
    VECTOR3;

    /** [value] as this kind (a copy for vectors); throws [IllegalArgumentException] when it does not fit. */
    fun coerce(value: Any?): Any = when (this) {
        NUMBER -> (value as? Number)?.toDouble()?.takeIf { it.isFinite() }
        BOOL -> value as? Boolean
        STRING -> value as? String
        VECTOR3 -> vectorOf(value)
    } ?: throw IllegalArgumentException("expected a ${name.lowercase()}, got ${value?.let { it::class.simpleName } ?: "null"}")

    companion object {
        /** The kind of a default value; null for a type no field can hold. */
        fun of(value: Any?): ScriptFieldKind? = when {
            value is Number -> NUMBER
            value is Boolean -> BOOL
            value is String -> STRING
            vectorOf(value) != null -> VECTOR3
            else -> null
        }

        /** A [Vector3f] copy, or a map with numeric `x`, `y` and `z` (a Lua table or a JavaScript object); else null. */
        fun vectorOf(value: Any?): Vector3f? = when (value) {
            is Vector3f -> Vector3f(value)
            is Map<*, *> -> {
                val x = value["x"] as? Number
                val y = value["y"] as? Number
                val z = value["z"] as? Number
                if (x != null && y != null && z != null) Vector3f(x.toFloat(), y.toFloat(), z.toFloat()) else null
            }
            else -> null
        }
    }
}

/** A data-only component type a project script registered: its type id (`script:Coin`) and its fields' defaults. */
class ScriptDataType(val typeId: String, defaults: Map<String, Any>) {
    /** Field name to default, in declaration order; numbers are doubles and vectors are copied on each read. */
    val defaults: Map<String, Any> = LinkedHashMap(defaults)

    val kinds: Map<String, ScriptFieldKind> = defaults.mapValues { (_, v) -> ScriptFieldKind.of(v)!! }

    /** The name scripts use (`Coin` for `script:Coin`). */
    val name: String get() = ScriptDataTypes.nameOf(typeId)

    fun create(): ScriptDataComponent = ScriptDataComponent(typeId)
}

/**
 * Data-only component types registered by project scripts (`hooks.component("Coin", mapOf("value" to 1))`). They all
 * share one engine class, [ScriptDataComponent], so they need no compiler and save without a registered class:
 * a scene keeps a component's values while its type is not registered (the script failed or was renamed).
 */
object ScriptDataTypes {
    const val PREFIX = "script:"

    private val types = ConcurrentHashMap<String, ScriptDataType>()

    /** Incremented on every change, so lists (Add Component) can refresh. */
    @Volatile
    var version: Int = 0
        private set

    /** `script:Coin` for `Coin` or `script:Coin`. */
    fun typeIdOf(name: String): String = if (name.startsWith(PREFIX)) name else PREFIX + name

    fun nameOf(typeId: String): String = typeId.removePrefix(PREFIX)

    /**
     * Registers [name] with the fields of [fields] (each value is the field's default and gives its kind). Throws
     * [IllegalArgumentException] for a blank name, no fields, or a default of an unsupported type. Returns false (and
     * changes nothing) when the type is already registered.
     */
    @Synchronized
    fun register(name: String, fields: Map<String, Any?>): Boolean {
        val typeName = nameOf(name)
        require(typeName.isNotBlank() && typeName.none { it.isWhitespace() }) { "component name '$name' must be one word" }
        require(fields.isNotEmpty()) { "component '$typeName' has no fields" }
        val defaults = fields.mapValues { (field, value) ->
            val kind = ScriptFieldKind.of(value)
                ?: throw IllegalArgumentException("field '$field' of '$typeName': a default must be a number, bool, string or vector")
            kind.coerce(value)
        }
        val typeId = typeIdOf(typeName)
        if (types.putIfAbsent(typeId, ScriptDataType(typeId, defaults)) != null) return false
        version++
        return true
    }

    @Synchronized
    fun unregister(name: String): Boolean {
        if (types.remove(typeIdOf(name)) == null) return false
        version++
        return true
    }

    operator fun get(name: String): ScriptDataType? = types[typeIdOf(name)]

    fun isRegistered(name: String): Boolean = types.containsKey(typeIdOf(name))

    /** Every registered type, sorted by name. */
    val all: List<ScriptDataType> get() = types.values.sortedBy { it.typeId }
}

/**
 * One instance of a script data type ([typeId], e.g. `script:Coin`). [values] holds every field; while the type is
 * registered, it starts from the type's defaults and only accepts its fields with values of their kind. Saved as one
 * JSON map: `{"typeId": "script:Coin", "values": {"value": 1.0, "spin": true}}`.
 */
@Serializable(with = ScriptDataComponentSerializer::class)
class ScriptDataComponent(typeId: String = "", saved: Map<String, Any> = emptyMap()) : Component() {
    val typeId: String = if (typeId.isEmpty()) "" else ScriptDataTypes.typeIdOf(typeId)

    /** The fields; scripts read and write it through `entity.data("Coin")`. */
    val values: MutableMap<String, Any?> = ScriptDataValues(this.typeId).apply {
        ScriptDataTypes[this@ScriptDataComponent.typeId]?.defaults?.forEach { (k, v) -> raw[k] = copyValue(v) }
        saved.forEach { (k, v) -> raw[k] = copyValue(v) }
    }

    init {
        if (this.typeId.isNotEmpty()) name = ScriptDataTypes.nameOf(this.typeId)
    }

    val dataType: ScriptDataType? get() = ScriptDataTypes[typeId]

    override fun reset() {
        val defaults = dataType?.defaults ?: return
        (values as ScriptDataValues).raw.clear()
        defaults.forEach { (k, v) -> (values as ScriptDataValues).raw[k] = copyValue(v) }
    }

    companion object {
        /** A component of the registered type [name] with its defaults; null when no such type is registered. */
        fun create(name: String): ScriptDataComponent? = ScriptDataTypes[name]?.create()
    }
}

private fun copyValue(v: Any): Any = if (v is Vector3f) Vector3f(v) else v

/** Checks writes against the type's fields while it is registered; without the type every value is kept as is. */
private class ScriptDataValues(private val typeId: String, val raw: LinkedHashMap<String, Any?> = LinkedHashMap()) :
    MutableMap<String, Any?> by raw {

    override fun put(key: String, value: Any?): Any? {
        val type = ScriptDataTypes[typeId]
        val kind = type?.kinds?.get(key)
            ?: ScriptFieldKind.of(raw[key])
            ?: throw IllegalArgumentException("'${ScriptDataTypes.nameOf(typeId)}' has no field '$key'")
        return raw.put(key, try {
            kind.coerce(value)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("${ScriptDataTypes.nameOf(typeId)}.$key: ${e.message}")
        })
    }

    override fun putAll(from: Map<out String, Any?>) = from.forEach { (k, v) -> put(k, v) }

    override fun remove(key: String): Any? = throw UnsupportedOperationException("fields of '$typeId' cannot be removed")

    override fun clear() = throw UnsupportedOperationException("fields of '$typeId' cannot be removed")

    override fun equals(other: Any?): Boolean = raw == other

    override fun hashCode(): Int = raw.hashCode()

    override fun toString(): String = raw.toString()
}

/** One JSON map per component; see [ScriptDataComponent]. JSON only. */
object ScriptDataComponentSerializer : KSerializer<ScriptDataComponent> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor(ScriptDataComponent::class.java.name)

    override fun serialize(encoder: Encoder, value: ScriptDataComponent) {
        val json = encoder as? JsonEncoder ?: throw SerializationException("ScriptDataComponent: JSON only")
        json.encodeJsonElement(
            JsonObject(
                linkedMapOf(
                    "enabled" to JsonPrimitive(value.enabled),
                    "name" to JsonPrimitive(value.name),
                    "typeId" to JsonPrimitive(value.typeId),
                    "values" to JsonObject(value.values.mapValues { (_, v) -> toJson(v) }),
                ),
            ),
        )
    }

    override fun deserialize(decoder: Decoder): ScriptDataComponent {
        val json = decoder as? JsonDecoder ?: throw SerializationException("ScriptDataComponent: JSON only")
        val obj = json.decodeJsonElement() as? JsonObject ?: throw SerializationException("ScriptDataComponent: expected an object")
        val values = (obj["values"] as? JsonObject)?.mapNotNull { (k, v) -> fromJson(v)?.let { k to it } }?.toMap().orEmpty()
        val typeId = (obj["typeId"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        return ScriptDataComponent(typeId, values).apply {
            (obj["enabled"] as? JsonPrimitive)?.booleanOrNull?.let { enabled = it }
            (obj["name"] as? JsonPrimitive)?.contentOrNull?.let { name = it }
        }
    }

    private fun toJson(v: Any?): JsonElement = when (v) {
        null -> JsonNull
        is Boolean -> JsonPrimitive(v)
        is Number -> JsonPrimitive(v)
        is String -> JsonPrimitive(v)
        is Vector3f -> JsonObject(mapOf("x" to JsonPrimitive(v.x), "y" to JsonPrimitive(v.y), "z" to JsonPrimitive(v.z)))
        else -> JsonPrimitive(v.toString())
    }

    private fun fromJson(e: JsonElement): Any? = when (e) {
        is JsonPrimitive -> when {
            e.isString -> e.content
            e.booleanOrNull != null -> e.booleanOrNull
            else -> e.doubleOrNull
        }
        is JsonObject -> ScriptFieldKind.vectorOf(e.mapValues { (_, v) -> (v as? JsonPrimitive)?.doubleOrNull })
        else -> null
    }
}
