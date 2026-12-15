package com.pafoid.skate.engine.assets.pack

import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.OutdatedSchemaException
import com.pafoid.skate.engine.assets.serialization.SchemaMigrations
import com.pafoid.skate.engine.assets.serialization.UnsupportedSchemaException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The project's compiled `Code/` module in an exported pack: [JAR_PATH] holds the classes the export
 * compiled, [INFO_PATH] names its entry point. A pack without [INFO_PATH] has no module.
 */
object PackedGameModule {
    /** Projects have no top-level `skate/` folder, so these never clash. */
    const val DIR = "skate/code"
    const val JAR_PATH = "$DIR/module.jar"
    const val INFO_PATH = "$DIR/module.json"
    const val TYPE = "JSON"
    const val JAR_TYPE = "UNKNOWN"

    /** [entry]: binary name of the `GameModule` class; [key]: the compile cache key. */
    @Serializable
    data class Info(val entry: String, val key: String)

    private val json = Json { prettyPrint = false; ignoreUnknownKeys = false }

    fun encode(info: Info): ByteArray {
        val body = json.encodeToJsonElement(Info.serializer(), info).jsonObject
        return SchemaMigrations().stamp(FileKind.GAME_MODULE, body).toString().toByteArray(Charsets.UTF_8)
    }

    /** No upgrade on load (GameEngine.md rule 8): any other schema throws [OutdatedSchemaException] or [UnsupportedSchemaException]. */
    fun decode(bytes: ByteArray): Info {
        val root = json.parseToJsonElement(bytes.toString(Charsets.UTF_8)).jsonObject
        val schema = root[SchemaMigrations.SCHEMA_KEY]?.jsonPrimitive?.int ?: 0
        if (schema < FileKind.GAME_MODULE.currentSchema) throw OutdatedSchemaException(FileKind.GAME_MODULE, schema)
        if (schema > FileKind.GAME_MODULE.currentSchema) throw UnsupportedSchemaException(FileKind.GAME_MODULE, schema)
        return json.decodeFromJsonElement(Info.serializer(), JsonObject(root - SchemaMigrations.SCHEMA_KEY))
    }

    fun inputs(jar: ByteArray, info: Info): List<PackInput> = listOf(
        PackInput(JAR_PATH, JAR_PATH, JAR_TYPE, jar),
        PackInput(INFO_PATH, INFO_PATH, TYPE, encode(info)),
    )

    /** The module of a pack read through [readBytes]; null when the pack has none. */
    class Loaded(val info: Info, val jar: ByteArray)

    fun read(readBytes: (String) -> ByteArray?): Loaded? {
        val info = readBytes(INFO_PATH)?.let(::decode) ?: return null
        val jar = readBytes(JAR_PATH) ?: error("$JAR_PATH is missing from the pack; export the game again")
        return Loaded(info, jar)
    }
}
