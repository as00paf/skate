package com.pafoid.skate.engine.assets.serialization

import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.contextual
import kotlinx.serialization.modules.polymorphic

/** [assetPaths] makes asset references project-relative on save and absolute on load while a project is open. */
class Serializer(val assetPaths: AssetPaths = AssetPaths()) {
    /** Rebuilt when a game registers more components. */
    val engineModule: SerializersModule get() = current().first

    private fun buildModule() = SerializersModule {
        contextual(Vector2iSerializer)
        contextual(Vector2fSerializer)
        contextual(Vector3fSerializer)
        contextual(Vector4fSerializer)
        contextual(QuaternionfSerializer)
        contextual(Matrix4fSerializer)

        polymorphic(Component::class) {
            ComponentRegistry.all.forEach { it.addTo(this) }
            defaultDeserializer(::missingComponentDeserializer)
        }
        polymorphicDefaultSerializer(Component::class, ::missingComponentSerializer)
    }

    @Volatile
    private var cache: Triple<SerializersModule, Json, Int>? = null

    private fun current(): Triple<SerializersModule, Json, Int> {
        val version = ComponentRegistry.version
        cache?.takeIf { it.third == version }?.let { return it }
        val module = buildModule()
        val json = Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
            serializersModule = module
        }
        return Triple(module, json, version).also { cache = it }
    }

    val json: Json get() = current().second

    inline fun <reified T> encode(value:T):String {
        return json.encodeToString<T>(value)
    }

    inline fun <reified T> decode(value: String): T {
        return json.decodeFromString<T>(value)
    }

    val migrations = SchemaMigrations()

    inline fun <reified T> encodeFile(kind: FileKind, value: T): String = fileText(kind, snapshot(value))

    /** [value] as it is now. Later changes to it do not reach the result, so [fileText] can run on another thread. */
    inline fun <reified T> snapshot(value: T): JsonObject =
        json.encodeToJsonElement(kotlinx.serialization.serializer<T>(), value) as JsonObject

    /** The text of a file of [kind] holding the [snapshot] [root]. Safe off the main thread. */
    fun fileText(kind: FileKind, root: JsonObject): String {
        val saved = when {
            kind == FileKind.PROJECT -> assetPaths.projectReferenceJson(root)
            kind.savesGuids -> assetPaths.referenceJson(root)
            else -> assetPaths.relativizeJson(root)
        }
        val relative = saved as JsonObject
        return json.encodeToString(JsonObject.serializer(), migrations.stamp(kind, relative))
    }

    /** Runs migrations on old or unversioned files first. */
    inline fun <reified T> decodeFile(kind: FileKind, text: String): T {
        val saved = savedJson(kind, text)
        if (kind == FileKind.SCENE) assetPaths.retryUnknownReferences()
        return json.decodeFromJsonElement(kotlinx.serialization.serializer<T>(), assetPaths.absoluteJson(saved))
    }

    /** The migrated content of a file of [kind], with its references as saved. */
    fun savedJson(kind: FileKind, text: String): JsonElement {
        val element = json.parseToJsonElement(text)
        return if (element is JsonObject) migrations.upgrade(kind, element) else element
    }
}
