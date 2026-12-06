package com.pafoid.skate.engine.assets.serialization

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Kinds of versioned data files. Files without a `schema` field are version 0. */
enum class FileKind(val currentSchema: Int) {
    SCENE(3),
    PREFAB(2),
    PROJECT(1)
}

class UnsupportedSchemaException(kind: FileKind, found: Int) :
    IllegalStateException("$kind file has schema $found, newer than supported ${kind.currentSchema}")

/**
 * A file saved by an older Skate version whose layout changed since (GameEngine.md rule 8: no upgrade-on-load code
 * while the engine is a work in progress). The message is shown to the user as is, in the open-scene error dialog.
 */
class OutdatedSchemaException(val kind: FileKind, val found: Int) : IllegalStateException(
    "This ${kind.label} was saved by an older Skate version (format $found, current ${kind.currentSchema}) and can no " +
        "longer be opened. Recreate it, or create a new project to get the current default scenes."
)

private val FileKind.label: String get() = name.lowercase()

/** A step that upgrades a JSON document from schema `from` to `from + 1`. */
fun interface Migration {
    fun migrate(root: JsonObject): JsonObject
}

class SchemaMigrations(
    private val migrations: Map<FileKind, Map<Int, Migration>> = DEFAULT
) {
    fun schemaOf(root: JsonObject): Int = root[SCHEMA_KEY]?.jsonPrimitive?.int ?: 0

    fun stamp(kind: FileKind, root: JsonObject): JsonObject =
        JsonObject(mapOf(SCHEMA_KEY to JsonPrimitive(kind.currentSchema)) + root.filterKeys { it != SCHEMA_KEY })

    /** Runs every migration from the file's schema up to the current one. */
    fun upgrade(kind: FileKind, element: JsonElement, target: Int = kind.currentSchema): JsonObject {
        var root = element.jsonObject
        var version = schemaOf(root)
        if (version > target) throw UnsupportedSchemaException(kind, version)
        while (version < target) {
            val step = migrations[kind]?.get(version) ?: throw OutdatedSchemaException(kind, version)
            root = step.migrate(root)
            version++
            root = JsonObject(root + (SCHEMA_KEY to JsonPrimitive(version)))
        }
        return root
    }

    companion object {
        const val SCHEMA_KEY = "schema"

        // v0 -> v1 only introduces the schema field; the layout is unchanged. Later layout changes bump the schema
        // without a migration (rule 8): older files fail with OutdatedSchemaException. Scenes v2 (REN-26): ambient
        // light in the environment, the sun as an entity. Scenes v3 and prefabs v2 (GPL-40h): characters as ECS components
        // (PlayerController lost behaviorId and configPath).
        val DEFAULT: Map<FileKind, Map<Int, Migration>> = FileKind.values().associateWith {
            mapOf(0 to Migration { root -> root })
        }
    }
}
