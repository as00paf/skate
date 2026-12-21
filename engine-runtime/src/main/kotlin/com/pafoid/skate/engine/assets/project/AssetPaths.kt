package com.pafoid.skate.engine.assets.project

import com.pafoid.skate.engine.assets.cooked.CookedFontFormat
import com.pafoid.skate.engine.assets.cooked.CookedModelFormat
import com.pafoid.skate.engine.assets.cooked.TextureCooker
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.GltfReferences
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.pack.PackedImportSettings
import com.pafoid.skate.engine.utils.AssetsResolver
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap

/**
 * Saved files store paths relative to the project folder, so a project can be moved or exported. In the editor
 * [absolute] turns them back into paths under [projectRoot]; an exported game reads them from [pack]. Engine defaults
 * are saved as `engine:<logical path>`, and a load → save round trip keeps them that way. Only values under
 * [PATH_KEYS] are rewritten in saved JSON; a guard test keeps that list in sync.
 *
 * Scenes and prefabs save a project model, image, font or material as its GUID ([referenceJson]), and a `.skmat` its
 * textures ([reference]), so a rename or move in the Project window keeps them working; [absoluteJson],
 * [localPath] and [readBytes] turn the GUID back into the file's current path.
 */
class AssetPaths {
    /** Null with no project, and in an exported game. */
    @Volatile
    var projectRoot: File? = null
        set(value) {
            field = value
            engineDefaults.invalidate()
        }

    /** Replaced in tests to point at another engine root. */
    @Volatile
    var engineDefaults: EngineDefaultResolver = EngineDefaultResolver(projectRoot = { projectRoot })

    @Volatile
    var pack: AssetsResolver? = null

    @Volatile
    private var references: Pair<Any?, ReferenceResolver>? = null

    private val extracted = ConcurrentHashMap<String, File>()
    private val cacheDir: File by lazy { Files.createTempDirectory("skate-assets").toFile().also { it.deleteOnExit() } }

    /** An engine default file becomes its `engine:` reference, a project file project-relative, anything else is unchanged. */
    fun relativize(path: String): String {
        if (path.isBlank() || EngineDefaults.isReference(path)) return path
        if (isAbsolute(path)) engineDefaults.referenceFor(File(path))?.let { return it }
        return relativize(path, projectRoot)
    }

    fun absolute(path: String): String {
        if (EngineDefaults.isReference(path)) return engineDefaults.resolve(path)?.path ?: path
        return absolute(path, projectRoot)
    }

    fun relativizeJson(element: JsonElement): JsonElement = if (projectRoot != null) rewrite(element) { relativize(it) } else element

    /** Also turns the model GUIDs of a saved scene or prefab ([referenceJson]) back into paths. */
    fun absoluteJson(element: JsonElement): JsonElement {
        if (projectRoot == null && pack?.initialized != true) return element
        return rewrite(element) { absolute(resolveReference(it)) }
    }

    /** A scene or prefab as saved: [relativizeJson], then each project model file becomes its GUID. */
    fun referenceJson(element: JsonElement): JsonElement {
        val root = projectRoot ?: return element
        return rewrite(element) { value -> relativize(value).let { modelGuidOf(value, it, root) ?: it } }
    }

    private fun modelGuidOf(original: String, relative: String, root: File): String? {
        if (!isGuidReferenced(relative) || EngineDefaults.isReference(relative)) return null
        val file = File(root, relative).takeIf { !isAbsolute(relative) && it.isFile }
        return file?.let { guidOf(it).value } ?: loadedGuids[key(absolute(original))]?.value
    }

    /** The GUID of a file saved by GUID becomes its path; anything else, and an unknown GUID, is unchanged. */
    fun resolveReference(value: String): String {
        val id = AssetId.parseOrNull(value) ?: return value
        val path = referenceResolver().resolve(id.value)?.takeIf(::isGuidReferenced)
        path?.let { loadedGuids[key(absolute(it))] = id }
        return path ?: value
    }

    private fun key(path: String): String = File(path).absoluteFile.normalize().path

    @Synchronized
    private fun referenceResolver(): ReferenceResolver {
        val context: Any? = projectRoot?.absolutePath ?: pack
        references?.takeIf { it.first == context }?.let { return it.second }
        return ReferenceResolver(this).also { references = context to it }
    }

    private fun packed(path: String): Boolean = pack?.let { it.initialized && it.find(path) != null } == true

    /** The pack wins over the disk. */
    fun readBytes(path: String): ByteArray? {
        if (path.isBlank()) return null
        val resolved = resolveReference(path)
        if (packed(resolved)) return pack?.resolveBytes(resolved)
        if (EngineDefaults.isReference(resolved)) return engineDefaults.resolve(resolved)?.readBytes()
        return File(absolute(resolved)).takeIf { it.isFile }?.readBytes()
    }

    /** Reads without loading the rest of the pack. Null when [path] is not packed, is gzipped, or the range is outside it. */
    fun readPackedRange(path: String, offset: Int, length: Int): ByteArray? {
        val resolver = pack?.takeIf { it.initialized } ?: return null
        val info = resolver.find(path) ?: return null
        return resolver.readRange(info, offset, length)
    }

    fun packedSize(path: String): Int? = pack?.takeIf { it.initialized }?.find(path)?.size

    fun readText(path: String): String? = readBytes(path)?.toString(Charsets.UTF_8)

    /** Sorted; empty without a pack. */
    fun packedFiles(dir: String): List<String> {
        val resolver = pack?.takeIf { it.initialized } ?: return emptyList()
        val prefix = dir.replace('\\', '/').trimEnd('/') + "/"
        return resolver.assetsAtlas.values.flatten().map { it.path }.filter { it.replace('\\', '/').startsWith(prefix) }.sorted()
    }

    /** Packed assets are extracted once to a temporary folder. The result may not exist. */
    fun localPath(path: String): String {
        if (path.isBlank()) return path
        val resolved = resolveReference(path)
        // The packed entry (it may be the project's override) before the engine's own copy.
        val engineDefault = EngineDefaults.isReference(resolved)
        if (engineDefault && !packed(resolved)) return engineDefaults.resolve(resolved)?.path ?: resolved
        val local = if (engineDefault) "" else absolute(resolved)
        if (local.isNotEmpty() && File(local).isFile) return local
        if (!packed(resolved)) return cookedTextureOnly(resolved) ?: local
        val target = extract(resolved)
        // Import settings are read from the sidecar next to the file.
        PackedImportSettings.sidecarPath(resolved).takeIf(::packed)?.let(::extract)
        // Read instead of the source: no Assimp in the game.
        if (CookedModelFormat.isCookable(resolved)) {
            CookedModelFormat.cookedPath(resolved).takeIf(::packed)?.let(::extract)
        }
        CookedFontFormat.cookedPath(resolved).takeIf(::packed)?.let(::extract)
        // Model files load their companions (.mtl, .bin, textures) from the same folder.
        val extension = resolved.substringAfterLast('.').lowercase()
        if (extension in MODEL_EXTENSIONS) siblingsInPack(resolved).forEach(::extract)
        // A .gltf may reference files in subfolders (textures/...): extract exactly those.
        if (extension == "gltf") gltfReferencesInPack(resolved, target).forEach(::extract)
        return target.path
    }

    /** The texture loader falls back to the cooked file when the image is missing, so the image's path is returned. */
    private fun cookedTextureOnly(path: String): String? {
        if (!TextureCooker.isCookable(path)) return null
        val cooked = TextureCooker.cookedPaths(path).firstOrNull(::packed) ?: return null
        extract(cooked)
        PackedImportSettings.sidecarPath(path).takeIf(::packed)?.let(::extract)
        return targetOf(path).path
    }

    private fun targetOf(path: String): File = File(cacheDir, path.replace('\\', '/').replace(":", "").trimStart('/'))

    private fun extract(path: String): File = extracted.getOrPut(path) {
        val target = targetOf(path)
        target.parentFile.mkdirs()
        target.writeBytes(pack?.resolveBytes(path) ?: ByteArray(0))
        target.deleteOnExit()
        target
    }

    private fun gltfReferencesInPack(gltf: String, extracted: File): List<String> =
        GltfReferences.uris(extracted.readText())
            .mapNotNull { GltfReferences.resolve(gltf, it) }
            .filter { packed(it) }

    private fun siblingsInPack(path: String): List<String> {
        val dir = path.replace('\\', '/').substringBeforeLast('/', "")
        val resolver = pack ?: return emptyList()
        return resolver.assetsAtlas.values.flatten().map { it.path }
            .filter { it.replace('\\', '/').substringBeforeLast('/', "") == dir && it != path }
    }

    companion object {
        val PATH_KEYS = setOf(
            "path", "filePath", "soundFilePath", "clips", "texturePath", "controllerPath", "materialPath",
            "defaultScene", "scenesPath", "iconPath", "splashPath", "projectPath", "ambienceClip", "splashClips", "fontPath",
        )

        private val MODEL_EXTENSIONS = setOf("obj", "gltf", "dae", "fbx")

        private val loadedGuids = ConcurrentHashMap<String, AssetId>()

        private val GUID_REFERENCED =
            FileType.MODEL_3D.extensions.toSet() + FileType.TEXTURE.extensions + FileType.FONT.extensions +
                FileType.MATERIAL.extensions

        fun isGuidReferenced(path: String): Boolean = path.substringAfterLast('.').lowercase() in GUID_REFERENCED

        /** A project file of a kind saved by GUID becomes its GUID (its sidecar created if missing). */
        fun reference(path: String, root: File?): String {
            val relative = relativize(path, root)
            return projectFileSavedByGuid(relative, root)?.let { guidOf(it).value } ?: relative
        }

        private fun projectFileSavedByGuid(relative: String, root: File?): File? = root
            ?.takeIf { isGuidReferenced(relative) && !EngineDefaults.isReference(relative) && !isAbsolute(relative) }
            ?.let { File(it, relative) }
            ?.takeIf { it.isFile }

        private fun guidOf(file: File): AssetId {
            AssetMeta.read(file)?.let { return it.guid }
            val meta = AssetMeta(guid = AssetId.generate(), importer = AssetMeta.importerFor(file))
            AssetMeta.write(file, meta)
            return meta.guid
        }

        private val WINDOWS_ABSOLUTE = Regex("^[A-Za-z]:[\\\\/]")

        /** Whatever OS runs the check. */
        fun isAbsolute(path: String): Boolean =
            WINDOWS_ABSOLUTE.containsMatchIn(path) || path.startsWith("/") || path.startsWith("\\\\") || File(path).isAbsolute

        /** Unchanged when [path] is outside [root]. */
        fun relativize(path: String, root: File?): String {
            if (root == null || path.isBlank() || !isAbsolute(path)) return path
            val base = root.absoluteFile.normalize()
            val file = File(path).absoluteFile.normalize()
            if (!file.startsWith(base) || file == base) return path
            return file.relativeTo(base).invariantSeparatorsPath
        }

        /** Unchanged unless relative and the file exists in [root] (engine paths stay relative to the working directory). */
        fun absolute(path: String, root: File?): String {
            if (root == null || path.isBlank() || isAbsolute(path)) return path
            val inRoot = File(root, path)
            return if (inRoot.exists()) inRoot.absoluteFile.normalize().path else path
        }

        fun rewrite(element: JsonElement, map: (String) -> String): JsonElement = when (element) {
            is JsonObject -> JsonObject(element.mapValues { (key, value) ->
                if (key in PATH_KEYS) rewriteValue(value, map) else rewrite(value, map)
            })
            is JsonArray -> JsonArray(element.map { rewrite(it, map) })
            else -> element
        }

        private fun rewriteValue(value: JsonElement, map: (String) -> String): JsonElement = when {
            value is JsonPrimitive && value.isString -> JsonPrimitive(map(value.content))
            value is JsonArray -> JsonArray(value.map { rewriteValue(it, map) })
            else -> rewrite(value, map)
        }
    }
}
