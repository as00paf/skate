package com.pafoid.skate.engine.assets.pack

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.physics3d.CookedCollisionMeshReader
import com.pafoid.skate.engine.physics3d.ModelCollisionMeshSource
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** An exported game has no `.meta` sidecars, so saved GUID references resolve through this table. Engine defaults' GUIDs are derived instead. */
object PackedGuids {
    /** Projects have no top-level `skate/` folder, so this never clashes. */
    const val PACK_PATH = "skate/guids.json"
    const val TYPE = "JSON"

    private val serializer = MapSerializer(String.serializer(), String.serializer())

    fun encode(table: Map<String, String>): ByteArray = Json.encodeToString(serializer, table.toSortedMap()).toByteArray(Charsets.UTF_8)

    fun decode(bytes: ByteArray): Map<String, String> = Json.decodeFromString(serializer, bytes.toString(Charsets.UTF_8))

    fun input(table: Map<String, String>): PackInput = PackInput(PACK_PATH, PACK_PATH, TYPE, encode(table))

    /** Anything but a GUID resolves as itself; null for an unknown GUID. */
    fun resolve(table: Map<String, String>, reference: String): String? {
        val id = AssetId.parseOrNull(reference) ?: return reference
        return table[id.value] ?: EngineDefaults.referenceOf(id)
    }

    /** Empty for older exports without the table. */
    fun read(paths: AssetPaths): Map<String, String> =
        paths.readBytes(PACK_PATH)?.let { runCatching { decode(it) }.getOrNull() }.orEmpty()

    fun collisionMeshSource(paths: AssetPaths): ModelCollisionMeshSource {
        val table by lazy { read(paths) }
        return ModelCollisionMeshSource(resolve = { resolve(table, it) }, localPath = paths::localPath) { path ->
            paths.packedModel(path)?.let { CookedCollisionMeshReader.read(it, path) }
                ?: ModelCollisionMeshSource.readModel(path)
        }
    }
}
