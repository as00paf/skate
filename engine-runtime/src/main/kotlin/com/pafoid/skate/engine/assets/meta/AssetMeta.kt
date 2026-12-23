package com.pafoid.skate.engine.assets.meta

import com.pafoid.skate.engine.assets.serialization.engineJson
import kotlinx.serialization.Serializable
import java.io.File

/** Bump [CURRENT_SCHEMA] and add a migration when the format changes. */
@Serializable
data class AssetMeta(
    val schema: Int = CURRENT_SCHEMA,
    val guid: AssetId,
    val importer: String = "",
    val settings: Map<String, String> = emptyMap()
) {
    companion object {
        const val CURRENT_SCHEMA = 1
        const val EXTENSION = "meta"

        private val sidecarLock = Any()

        fun sidecarOf(file: File): File = File(file.parentFile, "${file.name}.$EXTENSION")

        fun isSidecar(file: File): Boolean = file.name.endsWith(".$EXTENSION")

        fun encode(meta: AssetMeta): String = engineJson.encodeToString(serializer(), meta)

        fun decode(text: String): AssetMeta = engineJson.decodeFromString(serializer(), text)

        fun read(file: File): AssetMeta? =
            runCatching { decode(sidecarOf(file).readText()) }.getOrNull()

        fun write(file: File, meta: AssetMeta) {
            synchronized(sidecarLock) { sidecarOf(file).writeText(encode(meta)) }
        }

        /**
         * The sidecar of [file], created with a new GUID if it has none. Threads that ask for a new file's sidecar at
         * the same time (a scene save's writer and its caller) all get the one GUID that is on disk.
         */
        fun readOrCreate(file: File): AssetMeta = read(file) ?: synchronized(sidecarLock) {
            read(file) ?: AssetMeta(guid = AssetId.generate(), importer = importerFor(file)).also { write(file, it) }
        }

        fun importerFor(file: File): String = when (file.extension.lowercase()) {
            "png", "jpg", "jpeg", "webp", "bmp", "tga", "hdr" -> "texture"
            "obj", "fbx", "gltf", "glb", "dae" -> "model"
            "skanim" -> "animation"
            "skfracture" -> "fracture"
            "sksurface" -> "surface"
            "skfoliage" -> "foliage"
            "nav" -> "navigation"
            "aiprofile" -> "aiprofile"
            "wav", "ogg", "mp3" -> "sound"
            "glsl", "vert", "frag", "vs", "fs" -> "shader"
            "scene", "prefab", "json" -> "data"
            "blend" -> "blender"
            else -> "default"
        }
    }
}
