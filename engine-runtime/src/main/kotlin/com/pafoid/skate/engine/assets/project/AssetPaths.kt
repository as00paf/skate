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
import com.pafoid.skate.engine.ecs.prefab.PrefabOverrideKey
import com.pafoid.skate.engine.render.rhi.BlockFormat
import com.pafoid.skate.engine.render.rhi.RhiCaps
import com.pafoid.skate.engine.render.rhi.RhiContext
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
 * [PATH_KEYS] are rewritten in saved JSON; a guard test keeps that list in sync. A prefab instance's override counts as
 * the property it changes.
 *
 * Scenes and prefabs save a project model, prefab, script, image, font, material, sound, animation clip, animator
 * controller or character config as its GUID ([referenceJson]), and a `.skmat` its textures ([reference]), so a rename
 * or move in the Project window keeps them working; [absoluteJson], [localPath] and [readBytes] turn the GUID back
 * into the file's current path. The project
 * file saves its scenes, icon and splash the same way ([projectReferenceJson], [absoluteProjectJson]). Values under
 * [GUID_KEYS] are saved as GUIDs too, and stay GUIDs when loaded (their readers resolve GUIDs); [pathOf] gives the path
 * to show for one, [guidReference] the GUID to hold for a picked file.
 */
class AssetPaths {
    /** Null with no project, and in an exported game. */
    @Volatile
    var projectRoot: File? = null
        set(value) {
            field = value
            references = null
            located.clear()
            engineDefaults.invalidate()
        }

    /** Replaced in tests to point at another engine root. */
    @Volatile
    var engineDefaults: EngineDefaultResolver = EngineDefaultResolver(projectRoot = { projectRoot })

    @Volatile
    var pack: AssetsResolver? = null
        set(value) {
            field = value
            located.clear()
        }

    @Volatile
    private var references: Pair<Any?, ReferenceResolver>? = null

    /** Changes when project files move, so what holds paths read from saved files knows to read them again. */
    @Volatile
    var moveCount: Int = 0
        private set

    /** Every GUID is looked up again: a new file may already have the old name of the one it names. */
    @Synchronized
    fun filesMoved() {
        references = null
        moveCount++
    }

    internal var readGuid: (File) -> AssetId = ::guidOf
    internal var readSidecar: (File) -> AssetMeta? = AssetMeta::read

    private val extracted = ConcurrentHashMap<String, File>()
    private val folders = ConcurrentHashMap<File, Boolean>()

    /** An answer of [localPath] for a file of the [pack]. [caps] chose the cooked version that was taken out too. */
    private class Located(val caps: RhiCaps?, val file: String)

    private val located = ConcurrentHashMap<String, Located>()
    private val packedPaths = ConcurrentHashMap<String, String>()
    private val cacheDir: File by lazy { Files.createTempDirectory("skate-assets").toFile().also { it.deleteOnExit() } }

    /**
     * An engine default file becomes its `engine:` reference, a project file project-relative, a file [localPath] took
     * out of the [pack] its packed path, anything else is unchanged.
     */
    fun relativize(path: String): String {
        if (path.isBlank() || EngineDefaults.isReference(path)) return path
        packedPaths[path]?.let { return it }
        if (isAbsolute(path)) engineDefaults.referenceFor(File(path))?.let { return it }
        return relativize(path, projectRoot)
    }

    fun absolute(path: String): String {
        if (EngineDefaults.isReference(path)) return engineDefaults.resolve(path)?.path ?: path
        return absolute(path, projectRoot)
    }

    /**
     * [path] as a `.skmat` saves it: a project file of a kind saved by GUID becomes its GUID (its sidecar created if
     * missing), an engine default its `engine:` reference, anything else is [relativize]d.
     */
    fun reference(path: String): String = projectReference(relativize(path), projectRoot)

    /** Without a project only the files taken out of the [pack] change: their temporary paths die with the game. */
    fun relativizeJson(element: JsonElement): JsonElement = when {
        projectRoot != null -> rewrite(element, ::relativize)
        packedPaths.isNotEmpty() -> rewrite(element) { packedPaths[it] ?: it }
        else -> element
    }

    /**
     * Also turns the GUIDs of a saved scene or prefab ([referenceJson]) back into paths. The project is searched at
     * most once for those it does not know. With [retryUnknown] a GUID no file had is looked up again: its file may be
     * back.
     */
    fun absoluteJson(element: JsonElement, retryUnknown: Boolean = false): JsonElement {
        if (projectRoot == null && pack?.initialized != true) return element
        val references = HashSet<String>()
        rewrite(element) { it.also(references::add) }
        referenceResolver().find(references, retryUnknown)
        return rewrite(element) { absolute(resolveReference(it)) }
    }

    /** Component values as a tool shows them: [relativizeJson], and each GUID under [GUID_KEYS] as its file's path. */
    fun shownJson(element: JsonElement): JsonElement {
        if (projectRoot == null) return element
        return rewriteKeys(relativizeJson(element), GUID_KEYS) { pathOf(it) ?: it }
    }

    /** Component values given by a tool, as a loaded scene holds them: [absoluteJson], and a GUID under [GUID_KEYS]. */
    fun editedJson(element: JsonElement): JsonElement =
        rewriteKeys(absoluteJson(element), GUID_KEYS, ::guidReference)

    /** A scene or prefab read from the [pack]: each saved GUID ([referenceJson]) becomes the packed path it names. */
    fun packedJson(element: JsonElement): JsonElement =
        if (pack?.initialized == true) rewrite(element, ::resolveReference) else element

    /**
     * A scene or prefab as saved: [relativizeJson], then each project file of a kind saved by GUID becomes its GUID,
     * and so does every project file named under [GUID_KEYS]. One call reads each sidecar once; the next call reads it
     * again, as another program may have changed it.
     */
    fun referenceJson(element: JsonElement): JsonElement {
        val root = projectRoot ?: return element
        val guids = SidecarGuids(readGuid)
        val references = HashMap<String, String>()
        val saved = rewrite(element) { value ->
            references.getOrPut(value) { relativize(value).let { modelGuidOf(value, it, root, guids) ?: it } }
        }
        return rewriteKeys(saved, GUID_KEYS) { guidReference(it, guids) }
    }

    /**
     * The GUID of the project file at [path] (its sidecar created if missing), or the `engine:` reference of an engine
     * default. A GUID, and anything that is not a file in the project, is unchanged.
     */
    fun guidReference(path: String): String = guidReference(path, SidecarGuids(readGuid))

    private fun guidReference(path: String, guids: SidecarGuids): String {
        val root = projectRoot?.takeUnless { path.isBlank() || AssetId.parseOrNull(path) != null } ?: return path
        val relative = relativize(path)
        val file = File(root, relative)
        return when {
            EngineDefaults.isReference(relative) -> relative
            isAbsolute(relative) || !file.isFile -> path
            else -> guids.of(file).value
        }
    }

    /**
     * The project file as saved ([com.pafoid.skate.engine.assets.serialization.FileKind.PROJECT]): each project file
     * under [PROJECT_GUID_KEYS] (scenes, icon, splash) becomes its GUID, then [relativizeJson]. [absoluteProjectJson]
     * reads it back.
     */
    fun projectReferenceJson(element: JsonElement): JsonElement {
        val root = projectRoot ?: return element
        val guids = SidecarGuids(readGuid)
        val saved = rewriteProjectKeys(element) { value ->
            relativize(value).let { projectGuidOf(value, it, root, guids) ?: it }
        }
        return relativizeJson(saved)
    }

    private fun projectGuidOf(original: String, relative: String, root: File, guids: SidecarGuids): String? {
        if (relative.isBlank() || EngineDefaults.isReference(relative) || isAbsolute(relative)) return null
        val file = File(root, relative)
        val inMemory = if (isAbsolute(original)) original else file.path
        return if (file.isFile) guids.of(file).value else loadedGuids[loadedKey(inMemory, root)]?.value
    }

    private fun modelGuidOf(original: String, relative: String, root: File, guids: SidecarGuids): String? {
        if (!isGuidReferenced(relative) || EngineDefaults.isReference(relative)) return null
        val file = File(root, relative).takeIf { !isAbsolute(relative) && it.isFile }
        return file?.let { guids.of(it).value } ?: loadedGuids[loadedKey(original, root)]?.value
    }

    /** The GUID of a file saved by GUID becomes its path; anything else, and an unknown GUID, is unchanged. */
    fun resolveReference(value: String): String {
        val id = AssetId.parseOrNull(value) ?: return value
        val path = referenceResolver().resolve(id.value)?.takeIf(::isGuidReferenced)
        projectRoot?.let { root -> if (path != null) loadedGuids[loadedKey(path, root)] = id }
        return path ?: value
    }

    /**
     * The current path of the file a GUID names: project-relative, packed, or an `engine:` reference. Null when no file
     * has it; a path is unchanged.
     */
    fun pathOf(value: String): String? {
        val id = AssetId.parseOrNull(value) ?: return value
        return referenceResolver().resolve(id.value)?.takeIf { AssetId.parseOrNull(it) == null }?.let(::pathOf)
    }

    /** Searches the project at most once for all of [references], so that [pathOf] does not search for each. */
    fun findReferences(references: Collection<String>) = referenceResolver().find(references)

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
        val resolved = pathOf(path) ?: return null
        if (packed(resolved)) return pack?.resolveBytes(resolved)
        if (EngineDefaults.isReference(resolved)) return engineDefaults.resolve(resolved)?.readBytes()
        return File(absolute(resolved)).takeIf { it.isFile }?.readBytes()
    }

    /** Where [path], or the file a saved GUID names, is on disk; the pack is not searched. It may not exist. */
    fun fileOf(path: String): File = File(absolute(pathOf(path) ?: path))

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

    /**
     * Packed assets are extracted once to a temporary folder. The result may not exist. A packed entry (it may be the
     * project's override) wins over the engine's own copy. The files a loader looks for next to it are extracted too:
     * import settings, cooked versions, model companions (`.mtl`, `.bin`, textures) and what a `.gltf` references in
     * subfolders. A model packed with its cooked version stays in the pack: [packedModel] reads that version,
     * [isThere] says whether the model exists, and [sourcePath] extracts the model itself.
     */
    fun localPath(path: String): String {
        if (path.isBlank()) return path
        val caps = if (pack == null) null else RhiContext.caps
        return located[path]?.takeIf { it.caps === caps }?.file ?: locate(path, caps)
    }

    /** [localPath] for what reads the file of a model itself, never its cooked version. */
    fun sourcePath(path: String): String {
        val local = localPath(path)
        packedPaths[local]?.takeIf(::packed)?.let(::extract)
        return local
    }

    private fun locate(path: String, caps: RhiCaps?): String {
        val resolved = pathOf(path) ?: path
        return outsidePack(resolved) ?: takeOut(resolved).also { located[path] = Located(caps, it) }
    }

    /** Null when the [pack]'s copy is the one to use. */
    private fun outsidePack(resolved: String): String? {
        if (EngineDefaults.isReference(resolved)) {
            return if (packed(resolved)) null else engineDefaults.resolve(resolved)?.path ?: resolved
        }
        val local = absolute(resolved)
        return when {
            local.isNotEmpty() && File(local).isFile -> local
            packed(resolved) -> null
            else -> cookedTextureOnly(resolved) ?: local
        }
    }

    private fun takeOut(resolved: String): String {
        val target = if (cookedModelInPack(resolved) == null) extract(resolved) else targetOf(resolved)
        PackedImportSettings.sidecarPath(resolved).takeIf(::packed)?.let(::extract)
        CookedFontFormat.cookedPath(resolved).takeIf(::packed)?.let(::extract)
        cookedForDevice(resolved)?.let(::extract)
        val extension = resolved.substringAfterLast('.').lowercase()
        if (extension in MODEL_EXTENSIONS) siblingsInPack(resolved).forEach(::extract)
        if (extension == "gltf") gltfReferencesInPack(resolved).forEach(::extract)
        return target.path
    }

    /** What [localPath] gives for a model, without taking anything out of the pack. */
    fun loadedPath(path: String): String {
        val resolved = pathOf(path) ?: path
        return outsidePack(resolved) ?: targetOf(resolved).path
    }

    /** The cooked version, in the pack, of the model [localPath] gave [local] for. */
    fun packedModel(local: String): ByteArray? =
        packedPaths[local]?.let(::cookedModelInPack)?.let { pack?.resolveBytes(it) }

    /** Whether the file [localPath] gave [local] for exists, on the disk or in the pack. */
    fun isThere(local: String): Boolean = File(local).isFile || packedPaths[local]?.let(::cookedModelInPack) != null

    private fun cookedModelInPack(path: String): String? =
        if (CookedModelFormat.isCookable(path)) CookedModelFormat.cookedPath(path).takeIf(::packed) else null

    /** The cooked version of the image at [path] the GPU takes as it is; null on a desktop GPU, which takes none. */
    private fun cookedForDevice(path: String): String? {
        val formats = RhiContext.caps?.blockFormats.orEmpty()
        if (formats.isEmpty() || !TextureCooker.isCookable(path)) return null
        val preferred = TextureCooker.cookedPathFor(path, BlockFormat.ASTC_4X4 in formats)
        return (listOf(preferred) + TextureCooker.cookedPaths(path)).firstOrNull(::packed)
    }

    /** The texture loader falls back to the cooked file when the image is missing, so the image's path is returned. */
    private fun cookedTextureOnly(path: String): String? {
        if (!TextureCooker.isCookable(path)) return null
        val cooked = TextureCooker.cookedPaths(path).firstOrNull(::packed) ?: return null
        extract(cooked)
        PackedImportSettings.sidecarPath(path).takeIf(::packed)?.let(::extract)
        return targetOf(path).path
    }

    private fun targetOf(path: String): File {
        val target = File(cacheDir, path.replace('\\', '/').replace(":", "").trimStart('/'))
        packedPaths[target.absolutePath] = path
        return target
    }

    /** Atomic: a worker and the main thread may ask for one file at once, and neither may read half of it. */
    private fun extract(path: String): File = extracted.computeIfAbsent(path) {
        val target = targetOf(path)
        folders.computeIfAbsent(target.parentFile) { it.mkdirs() }
        target.writeBytes(pack?.resolveBytes(path) ?: ByteArray(0))
        target.deleteOnExit()
        target
    }

    private fun gltfReferencesInPack(gltf: String): List<String> =
        GltfReferences.uris(readText(gltf).orEmpty())
            .mapNotNull { GltfReferences.resolve(gltf, it) }
            .filter { packed(it) }

    private fun siblingsInPack(path: String): List<String> {
        val resolver = pack ?: return emptyList()
        return resolver.folderOf(path).filter { it != path && !isModel(it) }
    }

    companion object {
        val PATH_KEYS = setOf(
            "path", "filePath", "soundFilePath", "clips", "texturePath", "controllerPath", "materialPath",
            "defaultScene", "scenesPath", "iconPath", "splashPath", "projectPath", "ambienceClip", "splashClips", "fontPath",
            "controlsPath",
            "brokenPrefab", "weatherMap", "attackClip", "hitClip",
        )

        /**
         * Saved as the GUID of the project file they name, and loaded as that GUID: their readers take GUIDs
         * (`MeshCollider3D.meshRef`, `DestructibleComponent.fracture`, `NavigationComponent.navData` and
         * `AiComponent.tuningAsset`), so they are not [PATH_KEYS].
         */
        val GUID_KEYS = setOf("meshRef", "fracture", "navData", "tuningAsset")

        private val MODEL_EXTENSIONS = setOf("obj", "gltf", "dae", "fbx")

        private val loadedGuids = ConcurrentHashMap<String, AssetId>()

        /**
         * Saved as a GUID: models, prefabs (only `brokenPrefab` names them under [PATH_KEYS]), textures, fonts,
         * materials, sounds, `.skanim` clips and script sources (`ScriptComponent.path`): Kotlin
         * (`.kts`, `.kt`), Lua, TypeScript and JavaScript; listed here, not taken from `ScriptLanguage`, as assets do
         * not depend on scripting.
         */
        private val GUID_REFERENCED =
            FileType.MODEL_3D.extensions.toSet() + FileType.TEXTURE.extensions + FileType.FONT.extensions +
                FileType.SCRIPT_KOTLIN.extensions + setOf("lua", "ts", "js") + FileType.MATERIAL.extensions +
                FileType.PREFAB.extensions + FileType.SOUND.extensions + FileType.ANIMATION.extensions

        /** `.json` kinds: animator controllers and the configs `SkateTrickInputComponent.controlsPath` names. */
        private val GUID_REFERENCED_SUFFIXES = listOf(".character.json", ".controller.json")

        fun isGuidReferenced(path: String): Boolean =
            path.substringAfterLast('.').lowercase() in GUID_REFERENCED ||
                GUID_REFERENCED_SUFFIXES.any { path.endsWith(it, ignoreCase = true) }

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
                loadedGuids[loadedKey(path, root)] = id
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

        /** [reference] for a file known to be the project's own: an engine default's path is not recognised. */
        fun projectReference(path: String, root: File?): String {
            val relative = relativize(path, root)
            return projectFileSavedByGuid(relative, root)?.let { guidOf(it).value } ?: relative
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
                if (PrefabOverrideKey.propertyOf(key) in PATH_KEYS) rewriteValue(value, map) else rewrite(value, map)
            })
            is JsonArray -> JsonArray(element.map { rewrite(it, map) })
            else -> element
        }
    }
}

private fun projectFileSavedByGuid(relative: String, root: File?): File? = root
    ?.takeIf {
        AssetPaths.isGuidReferenced(relative) && !EngineDefaults.isReference(relative) &&
            !AssetPaths.isAbsolute(relative)
    }
    ?.let { File(it, relative) }
    ?.takeIf { it.isFile }

private fun loadedKey(path: String, root: File): String =
    (if (AssetPaths.isAbsolute(path)) File(path) else File(root, path)).absoluteFile.normalize().path

private fun guidOf(file: File): AssetId = AssetMeta.readOrCreate(file).guid

private class SidecarGuids(private val read: (File) -> AssetId) {
    private val known = HashMap<File, AssetId>()

    fun of(file: File): AssetId = known.getOrPut(file) { read(file) }
}

private fun rewriteValue(value: JsonElement, map: (String) -> String): JsonElement = when {
    value is JsonPrimitive && value.isString -> JsonPrimitive(map(value.content))
    value is JsonArray -> JsonArray(value.map { rewriteValue(it, map) })
    else -> AssetPaths.rewrite(value, map)
}

/** Rewrites the string values of [keys] only, wherever they are. */
private fun rewriteKeys(element: JsonElement, keys: Set<String>, map: (String) -> String): JsonElement =
    when (element) {
        is JsonObject -> JsonObject(element.mapValues { (key, value) ->
            val named = PrefabOverrideKey.propertyOf(key) in keys && value is JsonPrimitive && value.isString
            if (named) JsonPrimitive(map((value as JsonPrimitive).content)) else rewriteKeys(value, keys, map)
        })
        is JsonArray -> JsonArray(element.map { rewriteKeys(it, keys, map) })
        else -> element
    }

/** Cooked or not: no model needs another one beside it. */
private fun isModel(path: String): Boolean =
    CookedModelFormat.isCookable(path) || path.endsWith(".${CookedModelFormat.EXTENSION}", ignoreCase = true)
