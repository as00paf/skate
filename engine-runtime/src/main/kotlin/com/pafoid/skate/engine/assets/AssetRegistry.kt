package com.pafoid.skate.engine.assets

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.ui.GAME_SETTINGS_FILE_NAME
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Maps [AssetId]s to project-relative paths (`/`-separated). The `.meta` sidecar is the source of truth: moving a file
 * with its sidecar keeps the GUID. Engine defaults have a GUID derived from their `engine:` reference.
 */
class AssetRegistry(val root: File) {
    private val pathById = ConcurrentHashMap<AssetId, String>()
    private val idByPath = ConcurrentHashMap<String, AssetId>()

    val size: Int get() = pathById.size

    fun idOf(path: String): AssetId? =
        if (EngineDefaults.isReference(path)) EngineDefaults.idOf(path) else idByPath[normalize(path)]

    /** The project-relative path of [id], or the `engine:` reference for an engine default's derived GUID. */
    fun pathOf(id: AssetId): String? = pathById[id] ?: EngineDefaults.referenceOf(id)

    fun fileOf(id: AssetId): File? = pathById[id]?.let { File(root, it) }

    /** Accepts a GUID or a (possibly stale) path. */
    fun resolve(reference: String): String? {
        AssetId.parseOrNull(reference)?.let { return pathOf(it) }
        if (EngineDefaults.isReference(reference)) return EngineDefaults.logicalPath(reference)?.let { reference }
        val normalized = normalize(reference)
        return normalized.takeIf { idByPath.containsKey(it) }
    }

    /** Rescans [root]: creates missing sidecars, regenerates duplicated GUIDs, drops stale entries. */
    fun scan() {
        pathById.clear()
        idByPath.clear()
        // The root is always entered: a project opened as `.` (`skate batch .`) has a root named ".".
        val walk = root.walkTopDown()
            // A `.skterrain` folder is one asset: registered itself, its inner files are not.
            .onEnter { it == root || (!isFolderAsset(it) && isWalkedDir(it)) }
        val folders = root.walkTopDown().onEnter { it == root || isWalkedDir(it) }
            .filter { it != root && isFolderAsset(it) }
        (walk.filter(::isScannedFile) + folders)
            .distinct()
            .sortedBy { relativePath(it) }
            .forEach { register(it) }
    }

    fun register(file: File): AssetId {
        val path = relativePath(file)
        var meta = AssetMeta.read(file)
        val existing = meta?.guid?.let { pathById[it] }
        if (meta == null || (existing != null && existing != path)) {
            meta = (meta ?: AssetMeta(guid = AssetId.generate(), importer = AssetMeta.importerFor(file)))
                .copy(guid = AssetId.generate())
            AssetMeta.write(file, meta)
        }
        pathById[meta.guid]?.let { idByPath.remove(it) }
        idByPath[path]?.let { pathById.remove(it) }
        pathById[meta.guid] = path
        idByPath[path] = meta.guid
        return meta.guid
    }

    fun move(from: File, to: File): Boolean {
        if (!from.exists() || to.exists()) return false
        to.parentFile?.mkdirs()
        val sidecar = AssetMeta.sidecarOf(from)
        if (from.isFile && sidecar.exists() && AssetMeta.sidecarOf(to).exists()) return false
        val wasFile = from.isFile
        if (!from.renameTo(to)) return false
        if (wasFile) {
            if (sidecar.exists()) sidecar.renameTo(AssetMeta.sidecarOf(to))
            idByPath.remove(relativePath(from))?.let { id ->
                val newPath = relativePath(to)
                pathById[id] = newPath
                idByPath[newPath] = id
            }
        } else {
            scan()
        }
        return true
    }

    fun delete(file: File): Boolean {
        if (!file.isFile) return false
        idByPath.remove(relativePath(file))?.let { pathById.remove(it) }
        AssetMeta.sidecarOf(file).delete()
        return file.delete()
    }

    private fun isWalkedDir(dir: File): Boolean =
        !dir.name.startsWith(".") && dir.name != "builds" && dir.name != "Builds" && !isRootNonAssetDir(dir, root)

    /**
     * Falls back to canonical forms when the absolute paths spell the root differently (an 8.3 short name like
     * `RUNNER~1`, a symlink or junction), so a canonically resolved [file] still lands inside the project.
     */
    private fun isScannedFile(file: File): Boolean =
        file.isFile && !AssetMeta.isSidecar(file) && !file.name.startsWith(".") && file.name != "builds" &&
            file.name != "Builds" && !isToolSideFile(file) && !isNonAssetFile(file, root)

    private fun relativePath(file: File): String {
        val plain = runCatching { file.absoluteFile.relativeTo(root.absoluteFile).path }.getOrNull()
        if (plain != null && !escapesRoot(plain)) return normalize(plain)
        val canonical = runCatching { file.canonicalFile.relativeTo(root.canonicalFile).path }.getOrNull()
        return normalize(canonical?.takeUnless { escapesRoot(it) } ?: plain ?: file.absolutePath)
    }

    private fun escapesRoot(relative: String): Boolean = relative == ".." || relative.startsWith("..${File.separator}")

    companion object {
        private val TOOL_SIDE_FILE = Regex("""\.blend(\d+|@)$|\.part$""", RegexOption.IGNORE_CASE)

        /** Blender backups (`x.blend1`), its in-progress save (`x.blend@`) and our `.part` temp files: never assets. */
        fun isToolSideFile(file: File): Boolean = TOOL_SIDE_FILE.containsMatchIn(file.name)

        /**
         * Files at the project root that are never assets: the project file, docs and agent files
         * (`AGENTS.md`, `GAME.md`, a README), batch and log files (`*.jsonl`), files without an extension (`LICENSE`).
         */
        private val ROOT_NON_ASSET_EXTENSIONS = setOf("skateproject", "md", "markdown", "txt", "jsonl", "log", "")

        /** Project-root files the engine reads by name: the exporter writes its own `game.settings.json`. */
        private val ROOT_NON_ASSET_FILES = setOf(GAME_SETTINGS_FILE_NAME)

        /** Folders directly under the project root that never hold assets, whatever their case. */
        private val ROOT_NON_ASSET_DIRS = setOf("scenarios", "docs")

        /** True for a file [scan] never registers and gives no `.meta` (the project file is packed all the same). */
        fun isNonAssetFile(file: File, projectDir: File): Boolean =
            isNeverPacked(file, projectDir) ||
                (file.extension.lowercase() in ROOT_NON_ASSET_EXTENSIONS && isAtRoot(file, projectDir))

        /** The project's `game.settings.json`: neither registered nor packed (the exporter writes its own). */
        fun isNeverPacked(file: File, projectDir: File): Boolean =
            file.name.lowercase() in ROOT_NON_ASSET_FILES && isAtRoot(file, projectDir)

        private fun isAtRoot(file: File, projectDir: File): Boolean =
            file.absoluteFile.parentFile == projectDir.absoluteFile

        /** [SCENARIOS_DIR] or `docs/` directly under [projectDir]; a folder of that name deeper down is content. */
        fun isRootNonAssetDir(dir: File, projectDir: File): Boolean =
            dir.name.lowercase() in ROOT_NON_ASSET_DIRS && dir.absoluteFile.parentFile == projectDir.absoluteFile

        val FOLDER_ASSET_EXTENSIONS = setOf("skterrain")

        /** The project root's scenario folder: scenario files and baseline images, never assets. */
        const val SCENARIOS_DIR = "Scenarios"

        /** True for [SCENARIOS_DIR] directly under [projectDir], whatever its case; one deeper down is content. */
        fun isScenariosDir(dir: File, projectDir: File): Boolean =
            dir.name.equals(SCENARIOS_DIR, ignoreCase = true) && dir.absoluteFile.parentFile == projectDir.absoluteFile

        fun isFolderAsset(file: File): Boolean = file.isDirectory && file.extension.lowercase() in FOLDER_ASSET_EXTENSIONS
    }

    private fun normalize(path: String): String = path.replace('\\', '/').removePrefix("./").trimStart('/')
}
