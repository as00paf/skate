package com.pafoid.skate.engine.assets.prefab

import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.assets.serialization.obj
import com.pafoid.skate.engine.assets.serialization.string
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File

class PrefabStore(private val serializer: Serializer) {

    /** Returns the text written. */
    fun save(asset: PrefabAsset, file: File): String {
        val root = JsonObject(
            mapOf(
                "id" to JsonPrimitive(asset.id),
                "template" to asset.template
            )
        )
        file.parentFile?.mkdirs()
        return serializer.encodeFile(FileKind.PREFAB, root).also(file::writeText)
    }

    /** Refuses a file with Git conflict markers with a clear error instead of a JSON parse error. */
    fun load(file: File): PrefabAsset = decode(file.readText(), file)

    /** As [load], for [text] already read from [file]. */
    fun decode(text: String, file: File): PrefabAsset {
        if (hasConflictMarkers(text)) throw PrefabConflictException(file.name)
        val root = serializer.savedJson(FileKind.PREFAB, text).jsonObject
        val id = checkNotNull(root.string("id")) { "Prefab '${file.name}' has no id" }
        val template = checkNotNull(root.obj("template")) { "Prefab '${file.name}' has no template" }
        return PrefabAsset(id, template)
    }

    fun loadAll(root: File, onError: (File, Throwable) -> Unit = { _, _ -> }): Map<String, PrefabAsset> {
        val result = LinkedHashMap<String, PrefabAsset>()
        root.walkTopDown().filter { it.isFile && it.extension == EXTENSION }.sortedBy { it.path }.forEach { file ->
            try {
                val asset = load(file)
                result[asset.id] = asset
            } catch (e: Exception) {
                onError(file, e)
            }
        }
        return result
    }

    companion object {
        const val EXTENSION = "prefab"

        /** `<<<<<<< ` or `>>>>>>> ` at a line start, or the bare marker. */
        private val CONFLICT_MARKER = Regex("""^(<{7}|>{7})( |$)""", RegexOption.MULTILINE)

        fun hasConflictMarkers(text: String): Boolean = CONFLICT_MARKER.containsMatchIn(text)
    }
}

class PrefabConflictException(val fileName: String) :
    IllegalStateException("$fileName has unresolved Git conflict markers; resolve it in Version Control (Keep mine or Take theirs) first")
