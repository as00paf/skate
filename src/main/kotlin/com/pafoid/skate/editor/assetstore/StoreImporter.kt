package com.pafoid.skate.editor.assetstore

import com.pafoid.skate.editor.systems.AssetFolders
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.render.material.MaterialAsset
import java.io.File
import java.io.IOException
import java.time.Instant
import com.pafoid.skate.engine.assets.attribution.AttributionLedger
import com.pafoid.skate.engine.assets.attribution.LedgerEntry
import com.pafoid.skate.engine.assets.attribution.LedgerAuthor
import com.pafoid.skate.engine.assets.attribution.LedgerLicense

/** Everything needed to import one staged store item (built on an IO worker, executed by a command). */
data class StoreImportRequest(
    val details: StoreAssetDetails,
    val variant: StoreVariant,
    val stagingDir: File,
    val plan: ImportPlan,
    val modifications: List<String> = emptyList(),
) {
    val title: String get() = details.summary.title
    val ref: StoreAssetRef get() = details.summary.ref
}

/**
 * Result of [StoreImporter.stage]: files are copied and backed up, nothing is registered yet.
 * [backups] maps a project file to its previous content; the sidecar backup sits next to it (`AssetMeta.sidecarOf`).
 */
class StagedImport internal constructor(
    val request: StoreImportRequest,
    val targetDir: File,
    /** Item folders and single files this import owns (see [ImportLayout.roots]). */
    val roots: List<File>,
    val files: List<File>,
    val created: List<File>,
    val backups: Map<File, File>,
    /** Files of the previous version that the new version no longer has (backed up, still on disk). */
    val toRemove: List<File>,
    val previousEntry: LedgerEntry?,
    val backupDir: File,
)

/** What an import changed, so [StoreImporter.revert] can undo it exactly. */
class ImportOutcome(
    /** The main folder of the import (the model's or texture set's folder; a single file's type folder). */
    val targetDir: File,
    /** Item folders and single files this import owns; the ledger's `folders`. */
    val roots: List<File>,
    /** Every file of the imported version (registered, with `store.*` sidecar settings). */
    val files: List<File>,
    val created: List<File>,
    /** Previous content of files the import overwrote or removed; the key is the project file. */
    val backups: Map<File, File>,
    /** Files of the previous version that the new version no longer has. */
    val removed: List<File>,
    val previousEntry: LedgerEntry?,
)

/**
 * Where one import lands in the project's type folders (AST-26 §6, AST-28), for the item slug [slug]:
 * - a model (any `.gltf`/`.glb`/`.obj`; a Kenney/Quaternius pack too): every file under `Assets/Models/<slug>/`, its
 *   internal layout kept, so the model finds its `.bin` and textures;
 * - a texture set (several files, or a material): the files in `Assets/Textures/<slug>/` (or the files' type folder);
 * - a single file (an HDRI, one texture, a sound): `Assets/<Type>/<slug>.<ext>`;
 * - a generated material: `Assets/Materials/<slug>.skmat`.
 *
 * [destinations] are parallel to the plan's entries. [roots] are what the import owns: item folders and single files.
 */
internal class ImportLayout(val primary: File, val roots: List<File>, val destinations: List<File>, val material: File?)

/**
 * Copies staged files into the project's type folders ([ImportLayout]; AST-16 §7, AST-28) in two phases:
 * - [stage] (IO worker): checks, target folder, backups (files and sidecars), copies, `.skmat`. No registry or ledger.
 * - [commit] (main thread): removes dropped files via `AssetRegistry.delete`, one `registry.register(file)` per file,
 *   `store.*` sidecar settings, ledger entry.
 *
 * A re-import of the same item overwrites in place and keeps sidecars, so GUIDs survive; [revert] goes through
 * `AssetRegistry.delete` and restores backed-up files and sidecars.
 */
class StoreImporter(
    projectDir: File,
    private val registry: AssetRegistry,
    private val clock: () -> Instant = Instant::now,
) {
    /**
     * Canonical once, so every path built here agrees with [StorePaths.resolveInside]'s canonical results (an 8.3
     * short name such as `RUNNER~1`, `..` or a symlink in the project path would otherwise relativise to `../..`).
     */
    private val projectDir: File = projectDir.canonicalFile

    /** Both phases on the calling thread. */
    fun import(request: StoreImportRequest): ImportOutcome = commit(stage(request))

    fun stage(request: StoreImportRequest): StagedImport {
        val details = request.details
        val ref = request.ref
        if (!details.license.isKnown) throw IOException("Unknown license for ${ref.sourceId}; import blocked")
        requireStagingInProject(request.stagingDir)

        val previous = AttributionLedger.load(projectDir).find(ref.providerId, ref.sourceId)
        val owned = previous?.folders.orEmpty().mapNotNull(::ledgerFolder).toSet()
        val backupDir = File(request.stagingDir.parentFile, "$BACKUP_PREFIX${clock().toEpochMilli()}")

        val sources = request.plan.entries.map { entry ->
            val target = StorePaths.safeRelative(entry.targetPath)?.takeIf { StoreFormats.isImportable(it) }
                ?: throw IOException("Not importable: ${entry.targetPath}")
            val staged = StorePaths.resolveInside(request.stagingDir, entry.stagedPath)?.takeIf { it.isFile }
                ?: throw IOException("Missing staged file: ${entry.stagedPath}")
            staged to target
        }
        val layout = chooseLayout(request.plan, sources.map { it.second }, ref, owned)
        val targetDir = layout.primary

        val oldFiles = owned.flatMap { root -> if (root.isDirectory) projectFilesIn(root) else listOfNotNull(root.takeIf { it.isFile }) }
        val created = ArrayList<File>()
        val backups = LinkedHashMap<File, File>()
        val files = ArrayList<File>()
        val toRemove = ArrayList<File>()
        try {
            sources.forEachIndexed { index, (staged, _) ->
                val dst = layout.destinations[index]
                write(dst, created, backups, backupDir) { staged.copyTo(dst, overwrite = true) }
                files += dst
            }
            val byTarget = sources.map { it.second }.zip(layout.destinations).toMap()
            request.plan.material?.let { spec ->
                val dst = layout.material ?: throw IOException("No material target")
                val textures = spec.textures.mapValues { (_, path) ->
                    val texture = StorePaths.safeRelative(path)?.let { byTarget[it] } ?: throw IOException("Material texture is not imported: $path")
                    AssetPaths.relativize(texture.absolutePath, projectDir)
                }
                write(dst, created, backups, backupDir) { MaterialAsset(name = spec.name, textures = textures).save(dst) }
                files += dst
            }
            for (old in oldFiles) {
                if (files.any { it.canonicalFile == old.canonicalFile }) continue  // dst comes canonical from resolveInside
                backups[old] = backup(old, backupDir)
                toRemove += old
            }
        } catch (e: Exception) {
            rollbackStage(created, backups)
            backupDir.deleteRecursively()
            throw e
        }
        return StagedImport(request, targetDir, layout.roots, files, created, backups, toRemove, previous, backupDir)
    }

    fun commit(staged: StagedImport): ImportOutcome {
        val request = staged.request
        val ref = request.ref
        val details = request.details
        val removed = ArrayList<File>()
        val outcome = ImportOutcome(staged.targetDir, staged.roots, staged.files, staged.created, staged.backups, removed, staged.previousEntry)
        try {
            for (old in staged.toRemove) {
                registry.delete(old)
                removed += old
            }
            val ids = staged.files.map { file -> tag(file, ref, details.license) }
            val entry = LedgerEntry(
                assetIds = ids,
                provider = ref.providerId,
                sourceId = ref.sourceId,
                revision = ref.revision,
                variant = request.variant.id,
                title = details.summary.title,
                sourceUrl = details.sourceUrl,
                authors = details.authors.map { LedgerAuthor(it.name, it.url) },
                license = LedgerLicense(details.license.spdx, details.license.url),
                modifications = request.modifications + ndWarning(details.license, request.modifications),
                retrievedAt = clock().toString(),
                folders = staged.roots.map { StorePaths.relativeInside(projectDir, it) ?: throw IOException("Import target is outside the project: ${it.path}") },
            )
            AttributionLedger.save(projectDir, AttributionLedger.load(projectDir).upsert(entry))
        } catch (e: Exception) {
            revert(outcome, ref)
            throw e
        }
        pruneBackups(request.stagingDir.parentFile)
        return outcome
    }

    /** Undoes a staged-but-not-committed import (IO failure or a rejected request): raw file operations only. */
    fun discard(staged: StagedImport) {
        rollbackStage(staged.created, staged.backups)
        staged.roots.forEach(::deleteEmptyDirs)
    }

    /** Undoes [outcome]: created files via `AssetRegistry.delete`, overwritten/removed files restored from backups. */
    fun revert(outcome: ImportOutcome, ref: StoreAssetRef) {
        outcome.created.forEach { registry.delete(it) }
        for ((file, backup) in outcome.backups) {
            if (!backup.isFile) continue
            restore(file, backup)
            registry.register(file)
        }
        outcome.roots.forEach(::deleteEmptyDirs)
        val ledger = AttributionLedger.load(projectDir)
        val reverted = outcome.previousEntry?.let { ledger.upsert(it) } ?: ledger.remove(ref.providerId, ref.sourceId)
        AttributionLedger.save(projectDir, reverted)
    }

    /**
     * A ledger `folders` path if it resolves strictly inside one of this project's type folders (never a type folder
     * itself, never elsewhere); a shared or edited ledger is not trusted.
     */
    internal fun ledgerFolder(folder: String): File? {
        if (folder.isBlank()) return null
        val dir = StorePaths.resolveInside(projectDir, folder) ?: return null
        return dir.takeIf { candidate ->
            AssetFolder.entries.any { candidate.path.startsWith(ProjectLayout.typeDir(projectDir, it).canonicalFile.path + File.separator) }
        }
    }

    /**
     * The first [ImportLayout] for `<slug>`, `<slug>_2`, ... whose every root is free or already this item's ([owned]),
     * so a re-import overwrites in place and another item never shares a folder or file.
     */
    private fun chooseLayout(plan: ImportPlan, targets: List<String>, ref: StoreAssetRef, owned: Set<File>): ImportLayout {
        // The item's own name: a SimReady id is `<owner>/<dataset>/<package>`, its folder only `<package>`
        val base = StorePaths.slug(ref.sourceId.substringAfterLast('/'))
        for (n in 1..MAX_SLUG_TRIES) {
            val layout = layout(plan, targets, if (n == 1) base else "${base}_$n")
            if (layout.roots.all { it.canonicalFile in owned || isFree(it) }) return layout
        }
        throw IOException("No free folder for ${ref.sourceId}")
    }

    internal fun layout(plan: ImportPlan, targets: List<String>, slug: String): ImportLayout {
        fun typeDir(folder: AssetFolder) = ProjectLayout.typeDir(projectDir, folder)
        fun inside(dir: File, target: String) = StorePaths.resolveInside(dir, target) ?: throw IOException("Path escapes import folder: $target")
        val material = plan.material?.let { File(typeDir(AssetFolder.MATERIALS), "$slug.${MaterialAsset.EXTENSION}") }
        val isModel = targets.any { StoreFormats.extension(it) in StoreFormats.MODELS_GLTF + StoreFormats.MODELS_OBJ }
        val (primary, roots, destinations) = when {
            isModel -> {
                val dir = File(typeDir(AssetFolder.MODELS), slug)
                Triple(dir, listOf(dir), targets.map { inside(dir, it) })
            }
            targets.size == 1 && material == null -> {
                val target = targets.single()
                val folderDir = typeDir(folderFor(target))
                val file = File(folderDir, "$slug.${target.substringAfterLast('.')}")
                Triple(folderDir, listOf(file), listOf(file))
            }
            else -> {
                val folder = targets.groupingBy(::folderFor).eachCount().maxByOrNull { it.value }?.key ?: AssetFolder.TEXTURES
                val dir = File(typeDir(folder), slug)
                Triple(dir, listOf(dir), targets.map { inside(dir, it) })
            }
        }
        return ImportLayout(primary, roots + listOfNotNull(material), destinations, material)
    }

    /** A store file's type folder; images the editor does not class as textures (`.webp`) still go to `Textures/`. */
    private fun folderFor(target: String): AssetFolder =
        AssetFolders.folderFor(File(target)) ?: AssetFolder.TEXTURES

    private fun isFree(root: File): Boolean = !root.exists() || (root.isDirectory && root.listFiles().isNullOrEmpty())

    private fun requireStagingInProject(stagingDir: File) {
        if (!StorePaths.isProjectStaging(projectDir, stagingDir)) {
            throw IOException("Staging folder is not in the open project: ${stagingDir.path}")
        }
    }

    private inline fun write(dst: File, created: MutableList<File>, backups: MutableMap<File, File>, backupDir: File, copy: () -> Unit) {
        if (dst.isFile) {
            if (dst !in backups) backups[dst] = backup(dst, backupDir)
        } else {
            created += dst
        }
        dst.parentFile.mkdirs()
        copy()
    }

    /** Copies [file] and its sidecar (when present) under [backupDir], keeping the project-relative layout. */
    private fun backup(file: File, backupDir: File): File {
        val rel = StorePaths.relativeInside(projectDir, file) ?: throw IOException("Backup source is outside the project: ${file.path}")
        val copy = File(backupDir, rel)
        copy.parentFile.mkdirs()
        file.copyTo(copy, overwrite = true)
        AssetMeta.sidecarOf(file).takeIf { it.isFile }?.copyTo(AssetMeta.sidecarOf(copy), overwrite = true)
        return copy
    }

    private fun restore(file: File, backup: File) {
        file.parentFile?.mkdirs()
        backup.copyTo(file, overwrite = true)
        val sidecarBackup = AssetMeta.sidecarOf(backup)
        if (sidecarBackup.isFile) sidecarBackup.copyTo(AssetMeta.sidecarOf(file), overwrite = true)
    }

    private fun rollbackStage(created: List<File>, backups: Map<File, File>) {
        created.forEach { it.delete() }
        backups.forEach { (file, backup) -> if (backup.isFile) restore(file, backup) }
    }

    /** Keeps the newest [KEEP_BACKUPS] backup folders of one item (older undo steps can no longer restore). */
    private fun pruneBackups(itemDir: File?) {
        val dirs = itemDir?.listFiles { f -> f.isDirectory && f.name.startsWith(BACKUP_PREFIX) }.orEmpty()
        dirs.sortedByDescending { it.name.removePrefix(BACKUP_PREFIX).toLongOrNull() ?: 0L }.drop(KEEP_BACKUPS).forEach { it.deleteRecursively() }
    }

    /** Registers [file] (keeping an existing sidecar's GUID) and adds the `store.*` settings; no `AssetMeta` schema bump. */
    private fun tag(file: File, ref: StoreAssetRef, license: LicenseInfo): String {
        val id = registry.register(file)
        val meta = AssetMeta.read(file) ?: AssetMeta(guid = id, importer = AssetMeta.importerFor(file))
        val settings = meta.settings + mapOf(
            SETTING_PROVIDER to ref.providerId,
            SETTING_SOURCE_ID to ref.sourceId,
            SETTING_LICENSE to license.spdx,
        )
        AssetMeta.write(file, meta.copy(settings = settings))
        return id.value
    }

    private fun ndWarning(license: LicenseInfo, modifications: List<String>): List<String> =
        if (!license.derivatives && modifications.isNotEmpty()) listOf(ND_NOTE) else emptyList()

    private fun projectFilesIn(dir: File): List<File> =
        dir.walkTopDown().filter { it.isFile && !AssetMeta.isSidecar(it) }.toList()

    /** Removes empty folders under an item folder (and the folder itself); a single-file root is left alone. */
    private fun deleteEmptyDirs(dir: File) {
        if (!dir.isDirectory) return
        dir.walkBottomUp().filter { it.isDirectory && it.listFiles()?.isEmpty() == true }.forEach { it.delete() }
    }

    companion object {
        const val SETTING_PROVIDER = "store.provider"
        const val SETTING_SOURCE_ID = "store.sourceId"
        const val SETTING_LICENSE = "store.license"
        const val ND_NOTE = "no-derivatives license: format conversion recorded"
        const val BACKUP_PREFIX = "backup-"
        const val KEEP_BACKUPS = 5
        private const val MAX_SLUG_TRIES = 1000

        /** Deletes every re-import backup of the project (on project close, when the undo history goes away). */
        fun pruneAllBackups(projectDir: File) {
            val root = File(projectDir, "${StorePaths.PROJECT_HIDDEN_DIR}/${StorePaths.STAGING_DIR}")
            if (!root.isDirectory) return
            root.walkTopDown().filter { it.isDirectory && it.name.startsWith(BACKUP_PREFIX) }.toList().forEach { it.deleteRecursively() }
        }
    }
}
