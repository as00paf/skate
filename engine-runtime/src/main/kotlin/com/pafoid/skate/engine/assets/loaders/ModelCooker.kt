package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.cooked.CookCache
import com.pafoid.skate.engine.assets.cooked.CookedModel
import com.pafoid.skate.engine.assets.cooked.CookedModelFormat
import com.pafoid.skate.engine.assets.cooked.ImportCache
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.URLDecoder

/** Runs where Assimp does (the editor, the CLI), so the game reads `.skmodel` without it. */
object ModelCooker {
    /** Bump when a code change alters what [cook] writes for the same source and settings (as a schema bump). */
    const val VERSION = 1

    /** [VERSION], the format and the Assimp build: a change to any of them misses every ImportCache entry. */
    val importerVersion: String by lazy { "cooker=$VERSION;format=${CookedModelFormat.VERSION};assimp=$assimpVersion" }

    /** The ImportCache kind of `.skmodel` entries (model and clips). */
    val importKind: ImportCache.Kind by lazy {
        ImportCache.Kind("model", listOf(".${CookedModelFormat.EXTENSION}"), importerVersion)
    }

    /**
     * What [importKind]'s key covers besides the file's own bytes: the `.meta` settings baked into the parts and the
     * content of the files the model reads beside it (an OBJ's `mtllib`, a glTF's external buffers), so editing a
     * `.mtl` or `.bin` misses too.
     */
    fun cacheSettings(file: File, meta: AssetMeta? = AssetMeta.read(file)): Map<String, String> {
        val dir = file.absoluteFile.parentFile
        val settings = ModelImportSettings.from(meta?.settings.orEmpty()).cookingSettings()
        return settings + companionFiles(file).mapNotNull { companion ->
            val name = companion.relativeTo(dir).invariantSeparatorsPath
            CookCache.contentKey(COMPANION_KIND, companion)?.let { "$COMPANION_KIND.$name" to it }
        }
    }

    /** [file] as an [importKind] source, its `.meta` read once for both the settings and the GUID. */
    fun importSource(file: File): ImportCache.Source {
        val meta = AssetMeta.read(file)
        return ImportCache.Source(file, cacheSettings(file, meta), meta?.guid)
    }

    /** The existing files [file] references by relative path; empty for self-contained formats. */
    fun companionFiles(file: File): List<File> {
        val names = runCatching {
            when (file.extension.lowercase()) {
                "obj" -> file.readLines().map { it.trim() }.filter { it.startsWith("mtllib ") }
                    .flatMap { it.removePrefix("mtllib ").trim().split(' ') }
                "gltf" -> Json.parseToJsonElement(file.readText()).jsonObject["buffers"]?.jsonArray.orEmpty()
                    .mapNotNull { it.jsonObject["uri"]?.jsonPrimitive?.contentOrNull }
                    .filterNot { it.startsWith("data:") }
                    .map { URLDecoder.decode(it.replace("+", "%2B"), Charsets.UTF_8) }
                else -> emptyList()
            }
        }.getOrDefault(emptyList())
        return names.filter { it.isNotBlank() }.map { File(file.absoluteFile.parentFile, it).normalize() }
            .filter { it.isFile }.distinct().sortedBy { it.path }
    }

    private const val COMPANION_KIND = "companion"

    fun canCook(file: File): Boolean = CookedModelFormat.isCookable(file.name)

    /** Null when the file has neither a model nor clips. */
    fun cook(file: File): ByteArray? = read(file)?.let(CookedModelFormat::encode)

    /**
     * The model and clips of [file] from one Assimp import ([AssimpLoader.readModelAndClips]). Null when the file has
     * neither a model nor clips.
     */
    fun read(file: File): CookedModel? {
        if (!canCook(file)) return null
        val (model, clips) = AssimpLoader.readModelAndClips(file.path)
        val usable = model?.takeIf { it.parts.isNotEmpty() || it.skeleton != null }
        return if (usable == null && clips.isEmpty()) null else CookedModel(usable, clips)
    }
}
