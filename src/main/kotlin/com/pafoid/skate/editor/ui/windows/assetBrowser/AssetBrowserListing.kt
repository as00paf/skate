package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.assetimport.osm.CityGenerator
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.utils.Hashing
import java.io.File
import java.util.concurrent.ConcurrentHashMap

enum class EngineBadge(val labelKey: String) {
    /** Not copied into the project: the game uses the engine's file. */
    ENGINE("lbl.asset_browser.badge.engine"),
    /** A copy of an engine default (it overrides the engine's file). */
    ENGINE_COPY("lbl.asset_browser.badge.engine_copy"),
    MODIFIED("lbl.asset_browser.badge.modified"),
    UPDATE_AVAILABLE("lbl.asset_browser.badge.update_available");

    val tooltipKey: String get() = "$labelKey.tooltip"
}

data class BrowserEntry(
    val file: File,
    val folder: AssetFolder,
    val badges: List<EngineBadge> = emptyList(),
    /** The `engine:` reference of an engine default, copied or not; null for the project's own files. */
    val reference: String? = null,
    val modelTexture: Boolean = false,
) {
    val name: String get() = file.name
    val isEngineOnly: Boolean get() = EngineBadge.ENGINE in badges
    val path: String get() = if (isEngineOnly) reference!! else file.path
}

object AssetBrowserTabs {
    fun labelKey(folder: AssetFolder): String = "tab.asset_browser.${folder.name.lowercase()}"

    fun icon(folder: AssetFolder): String = when (folder) {
        AssetFolder.MODELS -> Icons.CUBE
        AssetFolder.ANIMATIONS -> Icons.FILM
        AssetFolder.TEXTURES -> Icons.FILE_IMAGE
        AssetFolder.MATERIALS -> Icons.PALETTE
        AssetFolder.SOUNDS -> Icons.MUSIC
        AssetFolder.SCRIPTS -> Icons.FILE_CODE
        AssetFolder.SHADERS -> Icons.MAGIC
        AssetFolder.FONTS -> Icons.FILE_FONT
        AssetFolder.DATA, AssetFolder.ITEMS -> Icons.FILE_TEXT
        AssetFolder.PREFABS -> Icons.CUBE
    }

    val ORDER: List<AssetFolder> = AssetFolder.entries
}

/**
 * Builds every tab's entries in one scan: the files of the assets root by type, then, with a project open, the engine
 * defaults it did not copy as [EngineBadge.ENGINE] entries.
 */
class AssetBrowserListing(
    private val engineRoot: File = File(System.getProperty("user.dir")),
    private val catalog: List<String> = EngineDefaults.CATALOG,
) {
    private data class Stamp(val length: Long, val modified: Long)
    private val hashes = ConcurrentHashMap<String, Pair<Stamp, String>>()

    fun build(projectRoot: File?): Map<AssetFolder, List<BrowserEntry>> {
        val root = AssetDiscovery.root(projectRoot, engineRoot)
        val resolver = EngineDefaultResolver(engineRoot) { projectRoot }
        val entries = foldCities(root, AssetDiscovery.discover(root)).mapValues { (folder, files) ->
            files.map { file ->
                val copy = if (projectRoot != null) copyBadges(file, resolver) else null
                BrowserEntry(
                    file, folder,
                    badges = copy?.second.orEmpty(),
                    reference = copy?.first,
                    modelTexture = folder == AssetFolder.TEXTURES && AssetDiscovery.isModelTexture(root, file),
                )
            }
        }.toMutableMap()
        if (projectRoot != null) {
            for ((folder, virtual) in engineOnly(resolver).groupBy { it.folder }) {
                entries[folder] = (entries[folder].orEmpty() + virtual).sortedWith(compareBy({ it.name.lowercase() }, { it.file.path }))
            }
        }
        return entries
    }

    /**
     * A generated city's chunk files (`Models/<slug>/`) fold into one tile for its snapshot (`Data/<slug>.osm.json`);
     * the physics meshes (`.collision.glb`) are not listed in Models.
     */
    private fun foldCities(root: File, found: Map<AssetFolder, List<File>>): Map<AssetFolder, List<File>> {
        val models = found[AssetFolder.MODELS] ?: return found
        val snapshots = found[AssetFolder.DATA].orEmpty()
            .filter { it.name.endsWith(CityGenerator.SNAPSHOT_SUFFIX) }
            .associateBy { it.name.removeSuffix(CityGenerator.SNAPSHOT_SUFFIX) }
        val folded = HashSet<String>()
        val kept = models.filter { file ->
            if (file.name.endsWith(CityGenerator.COLLISION_SUFFIX)) return@filter false
            val parts = runCatching { file.relativeTo(root).invariantSeparatorsPath }.getOrNull()?.split('/')
            val slug = parts?.getOrNull(1)?.takeIf { parts.size == 3 && parts[0] == AssetFolder.MODELS.dirName }
            if (slug != null && slug in snapshots) { folded += slug; false } else true
        }
        val tiles = folded.map { snapshots.getValue(it) }
        return found + (AssetFolder.MODELS to (kept + tiles).sortedWith(AssetDiscovery.byName))
    }

    private fun copyBadges(file: File, resolver: EngineDefaultResolver): Pair<String, List<EngineBadge>>? {
        val meta = runCatching { AssetMeta.read(file) }.getOrNull() ?: return null
        val logical = meta.settings[EngineDefaults.META_SOURCE] ?: return null
        val copied = meta.settings[EngineDefaults.META_SHA256]
        val badges = mutableListOf(EngineBadge.ENGINE_COPY)
        if (copied != null) {
            if (hash(file) != copied) badges += EngineBadge.MODIFIED
            val engine = resolver.engineFile(logical)
            if (engine != null && hash(engine) != copied) badges += EngineBadge.UPDATE_AVAILABLE
        }
        return EngineDefaults.reference(logical) to badges
    }

    private fun engineOnly(resolver: EngineDefaultResolver): List<BrowserEntry> = catalog.mapNotNull { reference ->
        val logical = EngineDefaults.logicalPath(reference) ?: return@mapNotNull null
        if (resolver.overrideFile(logical) != null) return@mapNotNull null
        val folder = folderOfLogical(logical) ?: return@mapNotNull null
        val file = resolver.engineFile(logical) ?: return@mapNotNull null
        BrowserEntry(file, folder, listOf(EngineBadge.ENGINE), reference)
    }

    private fun folderOfLogical(logical: String): AssetFolder? {
        val top = logical.substringBefore('/')
        return AssetFolder.entries.firstOrNull { it.dirName == top } ?: AssetDiscovery.folderOf(File(logical))
    }

    private fun hash(file: File): String {
        val stamp = Stamp(file.length(), file.lastModified())
        hashes[file.absolutePath]?.let { (s, h) -> if (s == stamp) return h }
        return Hashing.sha256(file).also { hashes[file.absolutePath] = stamp to it }
    }
}
