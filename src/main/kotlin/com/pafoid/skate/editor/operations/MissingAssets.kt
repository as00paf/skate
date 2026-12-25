package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.array
import com.pafoid.skate.engine.assets.serialization.string
import com.pafoid.skate.engine.assets.serialization.textOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

private const val TEXTURES = "textures"
private const val TERRAIN_FILE = "terrain.json"
private const val SHOWN_USERS = 3
private val REFERENCE_KEYS =
    AssetPaths.PATH_KEYS + AssetPaths.GUID_KEYS + setOf(TEXTURES, "asset", "model", "prefab", "material", "texture")
private val FOLLOWED = listOf(".skmat", ".skfoliage", ".prefab", ".controller.json", ".character.json")

internal class MissingAssets(private val paths: AssetPaths, private val projectDir: File) {
    private val missing = LinkedHashMap<String, LinkedHashSet<String>>()
    private val fileReferences = HashMap<File, List<String>>()
    private val existing = HashMap<String, File>()
    private val lost = HashMap<String, File>()

    init {
        projectDir.walkTopDown()
            .onEnter { it == projectDir || (!it.name.startsWith(".") && !it.name.equals("builds", ignoreCase = true)) }
            .filter { it.isFile && AssetMeta.isSidecar(it) }
            .forEach { sidecar ->
                val asset = File(sidecar.parentFile, sidecar.name.removeSuffix(".${AssetMeta.EXTENSION}"))
                val guid = runCatching { AssetMeta.read(asset)?.guid?.value }.getOrNull()
                if (guid != null) (if (asset.exists()) existing else lost)[guid] = asset
            }
    }

    fun addScene(scene: String, root: JsonObject) {
        addComponents(root, scene)
        addChildren(root, parent = "", scene)
    }

    fun addRequested(references: List<String>) {
        references.filter { fileOf(it)?.exists() != true }.forEach { missing.getOrPut(shown(it)) { LinkedHashSet() } }
    }

    fun warnings(): List<String> = missing.map { (asset, users) ->
        val more = if (users.size > SHOWN_USERS) " and ${users.size - SHOWN_USERS} more" else ""
        val used = if (users.isEmpty()) "" else ", used by ${users.take(SHOWN_USERS).joinToString()}$more"
        "Missing asset: $asset$used"
    }

    private fun addChildren(node: JsonObject, parent: String, scene: String) {
        node.array("children").orEmpty().filterIsInstance<JsonObject>().forEach { child ->
            val path = parent + child.string("name")
            addComponents(child, "$path in $scene")
            addChildren(child, "$path/", scene)
        }
    }

    private fun addComponents(node: JsonObject, user: String) {
        node.array("components").orEmpty().forEach { component ->
            missingIn(references(component), HashSet()).forEach { missing.getOrPut(it) { LinkedHashSet() } += user }
        }
    }

    private fun missingIn(references: List<String>, followed: MutableSet<File>): Set<String> {
        val found = LinkedHashSet<String>()
        references.filterNot(::isEngineDefault).forEach { reference ->
            val file = fileOf(reference)
            if (file?.exists() != true) {
                found += shown(reference)
            } else if (followed.add(file)) {
                found += missingIn(fileReferences.getOrPut(file) { referencesIn(file) }, followed)
            }
        }
        return found
    }

    private fun referencesIn(file: File): List<String> {
        val source = if (file.isDirectory) File(file, TERRAIN_FILE) else file
        if (!file.isDirectory && FOLLOWED.none { file.name.endsWith(it, ignoreCase = true) }) return emptyList()
        return runCatching { references(Json.parseToJsonElement(source.readText())) }.getOrDefault(emptyList())
    }

    private fun fileOf(reference: String): File? {
        val id = AssetId.parseOrNull(reference)
        return when {
            id != null -> existing[id.value]
            EngineDefaults.isReference(reference) -> paths.engineDefaults.resolve(reference)
            else -> File(paths.absolute(reference))
        }
    }

    private fun shown(reference: String): String {
        val path = AssetId.parseOrNull(reference)?.let { lost[it.value]?.path } ?: reference
        return AssetPaths.relativize(path, projectDir).replace('\\', '/')
    }
}

private fun references(element: JsonElement, named: Boolean = false, inTextures: Boolean = false): List<String> =
    when (element) {
        is JsonObject -> element.flatMap { (key, value) ->
            references(value, inTextures || key in REFERENCE_KEYS, key == TEXTURES)
        }
        is JsonArray -> element.flatMap { references(it, named) }
        is JsonPrimitive -> listOfNotNull(element.textOrNull()?.takeIf { named && namesAsset(it) })
    }

private fun namesAsset(value: String) = AssetId.parseOrNull(value) != null || AssetPaths.isGuidReferenced(value)

private fun isEngineDefault(reference: String) = EngineDefaults.isReference(reference) ||
    AssetId.parseOrNull(reference)?.let(EngineDefaults::referenceOf) != null
