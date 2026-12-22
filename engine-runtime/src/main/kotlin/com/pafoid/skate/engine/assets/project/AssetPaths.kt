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
 * Scenes and prefabs save a project model or script as its GUID ([referenceJson]), so a rename or move in the Project
 * window keeps them working; [absoluteJson] turns the GUID back into the file's current path. The project file
 * saves its scenes, icon and splash the same way ([projectReferenceJson], [absoluteProjectJson]).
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

    /** Also turns the model and script GUIDs of a saved scene or prefab ([referenceJson]) back into paths. */
    fun absoluteJson(element: JsonElement): JsonElement {
        if (projectRoot == null && pack?.initialized != true) return element
        return rewrite(element) { absolute(modelPathOf(it)) }
    }

    /** A scene or prefab read from the [pack]: each saved GUID ([referenceJson]) becomes the packed path it names. */
    fun packedJson(element: JsonElement): JsonElement =
        if (pack?.initialized == true) rewrite(element, ::modelPathOf) else element

    /** A scene or prefab as saved: [relativizeJson], then each project model or script file becomes its GUID. */
    fun referenceJson(element: JsonElement): JsonElement {
        val root = projectRoot ?: return element
        return rewrite(element) { value -> relativize(value).let { modelGuidOf(value, it, root) ?: it } }
    }

    /**
     * The project file as saved ([com.pafoid.skate.engine.assets.serialization.FileKind.PROJECT]): each project file
     * under [PROJECT_GUID_KEYS] (scenes, icon, splash) becomes its GUID, then [relativizeJson]. [absoluteProjectJson]
     * reads it back.
     */
    fun projectReferenceJson(element: JsonElement): JsonElement {
        val root = projectRoot ?: return element
        val guids = rewriteProjectKeys(element) { value ->
            relativize(value).let { projectGuidOf(value, it, root) ?: it }
        }
        return relativizeJson(guids)
    }

    private fun projectGuidOf(original: String, relative: String, root: File): String? {
        if (relative.isBlank() || EngineDefaults.isReference(relative) || isAbsolute(relative)) return null
        val file = File(root, relative)
        val inMemory = if (isAbsolute(original)) original else file.path
        return if (file.isFile) guidOf(file).value else loadedGuids[key(inMemory)]?.value
    }

    private fun modelGuidOf(original: String, relative: String, root: File): String? {
        if (!isGuidReferenced(relative) || EngineDefaults.isReference(relative)) return null
        val file = File(root, relative).takeIf { !isAbsolute(relative) && it.isFile }
        return file?.let { guidOf(it).value } ?: loadedGuids[key(absolute(original))]?.value
    }

    private fun guidOf(file: File): AssetId {
        AssetMeta.read(file)?.let { return it.guid }
        val meta = AssetMeta(guid = AssetId.generate(), importer = AssetMeta.importerFor(file))
        AssetMeta.write(file, meta)
        return meta.guid
    }

    private fun modelPathOf(value: String): String {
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

    /** The pack wins over the disk. A saved GUID ([referenceJson]) reads the file it names; null when unknown. */
    fun readBytes(path: String): ByteArray? {
        if (path.isBlank()) return null
        if (AssetId.parseOrNull(path) != null) {
            return referenceResolver().resolve(path)?.takeIf { AssetId.parseOrNull(it) == null }?.let(::readBytes)
        }
        if (packed(path)) return pack?.resolveBytes(path)
        if (EngineDefaults.isReference(path)) return engineDefaults.resolve(path)?.readBytes()
        return File(absolute(path)).takeIf { it.isFile }?.readBytes()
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
        // The packed entry (it may be the project's override) before the engine's own copy.
        if (EngineDefaults.isReference(path) && !packed(path)) return engineDefaults.resolve(path)?.path ?: path
        val local = if (EngineDefaults.isReference(path)) "" else absolute(path)
        if (local.isNotEmpty() && File(local).isFile) return local
        if (!packed(path)) return cookedTextureOnly(path) ?: local
        val target = extract(path)
        // Import settings are read from the sidecar next to the file.
        PackedImportSettings.sidecarPath(path).takeIf(::packed)?.let(::extract)
        // Read instead of the source: no Assimp in the game.
        if (CookedModelFormat.isCookable(path)) CookedModelFormat.cookedPath(path).takeIf(::packed)?.let(::extract)
        CookedFontFormat.cookedPath(path).takeIf(::packed)?.let(::extract)
        // Model files load their companions (.mtl, .bin, textures) from the same folder.
        if (path.substringAfterLast('.').lowercase() in MODEL_EXTENSIONS) siblingsInPack(path).forEach(::extract)
        // A .gltf may reference files in subfolders (textures/...): extract exactly those.
        if (path.substringAfterLast('.').equals("gltf", ignoreCase = true)) gltfReferencesInPack(path, target).forEach(::extract)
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

        /**
         * Saved as a GUID: models, textures, fonts and script sources (`ScriptComponent.path`): Kotlin (`.kts`, `.kt`),
         * Lua, TypeScript and JavaScript; listed here, not taken from `ScriptLanguage`, as assets do not depend on
         * scripting.
         */
        private val GUID_REFERENCED =
            FileType.MODEL_3D.extensions.toSet() + FileType.TEXTURE.extensions + FileType.FONT.extensions +
                FileType.SCRIPT_KOTLIN.extensions + setOf("lua", "ts", "js")

        fun isGuidReferenced(path: String): Boolean = path.substringAfterLast('.').lowercase() in GUID_REFERENCED

        /** Top-level keys of the project file saved as GUIDs ([projectReferenceJson]), whatever the file's kind. */
        val PROJECT_GUID_KEYS = setOf("defaultScene", "scenesPath", "iconPath", "splashPath")

        /** One per project folder: the editor reads the project file again for its recent-projects lists. */
        private val projectResolvers = ConcurrentHashMap<String, ReferenceResolver>()

        private fun projectResolver(root: File): ReferenceResolver {
            val dir = root.absoluteFile.normalize()
            return projectResolvers.getOrPut(dir.path) { ReferenceResolver(AssetPaths().apply { projectRoot = dir }) }
        }

        /** The project-relative path of the file a project-file GUID names; [value] when it is no GUID or unknown. */
        fun resolveProjectReference(value: String, root: File): String {
            val id = AssetId.parseOrNull(value) ?: return value
            val path = projectResolver(root).resolve(id.value)?.takeIf { AssetId.parseOrNull(it) == null }
            if (path != null && !EngineDefaults.isReference(path)) {
                loadedGuids[File(root, path).absoluteFile.normalize().path] = id
            }
            return path ?: value
        }

        /** The project file as the editor reads it: GUIDs under [PROJECT_GUID_KEYS] become paths, all under [root]. */
        fun absoluteProjectJson(element: JsonElement, root: File): JsonElement =
            rewrite(rewriteProjectKeys(element) { resolveProjectReference(it, root) }) { absolute(it, root) }

        private fun rewriteProjectKeys(element: JsonElement, map: (String) -> String): JsonElement {
            if (element !is JsonObject) return element
            return JsonObject(element.mapValues { (key, value) ->
                if (key in PROJECT_GUID_KEYS) rewriteValue(value, map) else value
            })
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
