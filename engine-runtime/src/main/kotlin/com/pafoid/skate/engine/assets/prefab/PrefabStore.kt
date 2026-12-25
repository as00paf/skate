package com.pafoid.skate.engine.assets.prefab

import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.assets.serialization.obj
import com.pafoid.skate.engine.assets.serialization.string
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

class PrefabStore(private val serializer: Serializer) {

    fun save(asset: PrefabAsset, file: File) {
        val root = JsonObject(
            mapOf(
                "id" to JsonPrimitive(asset.id),
                "template" to asset.template
            )
        )
        file.parentFile?.mkdirs()
        file.writeText(serializer.encodeFile(FileKind.PREFAB, root))
    }

    /** Refuses a file with Git conflict markers with a clear error instead of a JSON parse error. */
    fun load(file: File): PrefabAsset {
        val text = file.readText()
        if (hasConflictMarkers(text)) throw PrefabConflictException(file.name)
        val root = serializer.decodeFile<JsonObject>(FileKind.PREFAB, text)
        val id = root.string("id") ?: throw IllegalStateException("Prefab '${file.name}' has no id")
        val template = root.obj("template") ?: throw IllegalStateException("Prefab '${file.name}' has no template")
        val saved = (serializer.json.parseToJsonElement(text) as? JsonObject)?.obj("template") ?: template
        return PrefabAsset(id, template, saved)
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
