package com.pafoid.skate.engine.assets.serialization

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Files without a `schema` field are version 0. */
enum class FileKind(val currentSchema: Int, val savesGuids: Boolean = false) {
    /** 4: project models are saved by GUID. */
    SCENE(4, savesGuids = true),

    /** `skate/code/module.json` in an exported pack (PackedGameModule). */
    GAME_MODULE(1),

    /** 3: project models are saved by GUID. */
    PREFAB(3, savesGuids = true),

    /** 2: the default scene, scene list, icon and splash are saved by GUID (AssetPaths.projectReferenceJson). */
    PROJECT(2),

    /** The binary `.skmodel` (CookedModelFormat.VERSION), checked by its own header, not a JSON `schema` field. */
    COOKED_MODEL(2),

    /** `.skate/cache/import/index.json` (ImportCache): derived data, an old one is deleted, never upgraded. */
    IMPORT_CACHE_INDEX(1),
}

class UnsupportedSchemaException(kind: FileKind, found: Int) :
    IllegalStateException("$kind file has schema $found, newer than supported ${kind.currentSchema}")

/** No upgrade-on-load code while the engine is a work in progress (GameEngine.md rule 8). The message is shown to the user as is. */
class OutdatedSchemaException(val kind: FileKind, val found: Int) : IllegalStateException(
    "This ${kind.label} was saved by an older Skate version (format $found, current ${kind.currentSchema}) and can no " +
        "longer be opened. Recreate it, or create a new project to get the current default scenes."
)

private val FileKind.label: String get() = name.lowercase()

fun interface Migration {
    fun migrate(root: JsonObject): JsonObject
}

class SchemaMigrations(
    private val migrations: Map<FileKind, Map<Int, Migration>> = DEFAULT
) {
    fun schemaOf(root: JsonObject): Int = root[SCHEMA_KEY]?.jsonPrimitive?.int ?: 0

    fun stamp(kind: FileKind, root: JsonObject): JsonObject =
        JsonObject(mapOf(SCHEMA_KEY to JsonPrimitive(kind.currentSchema)) + root.filterKeys { it != SCHEMA_KEY })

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

        // v0 -> v1 only adds the schema field. Later layout changes bump the schema without a migration (rule 8), so older
        // files fail with OutdatedSchemaException.
        val DEFAULT: Map<FileKind, Map<Int, Migration>> = FileKind.values().associateWith {
            mapOf(0 to Migration { root -> root })
        }
    }
}
