package com.pafoid.skate.editor.assetstore

import com.pafoid.skate.editor.systems.AssetFolders
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.attribution.AttributionLedger
import com.pafoid.skate.engine.assets.attribution.LedgerAuthor
import com.pafoid.skate.engine.assets.attribution.LedgerEntry
import com.pafoid.skate.engine.assets.attribution.LedgerLicense
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.render.material.MaterialAsset
import com.pafoid.skate.engine.utils.Hashing
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.time.Instant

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

class StagedImport internal constructor(
    val request: StoreImportRequest,
    layout: ImportLayout,
    val files: List<File>,
    internal val writes: StageWrites,
    val toRemove: List<File>,
    val previousEntry: LedgerEntry?,
) {
    val targetDir: File = layout.primary
    val roots: List<File> = layout.roots
    val replaced: Map<File, File> = replacedFiles(toRemove, files.zip(writes.keptMetas))
    val created: List<File> get() = writes.created
    val backups: Map<File, File> get() = writes.backups
}

private fun replacedFiles(removed: List<File>, imported: List<Pair<File, AssetMeta?>>): Map<File, File> {
    val newFiles = imported.mapNotNull { (file, meta) -> meta?.let { it.guid to file } }.toMap()
    return removed.mapNotNull { old -> AssetMeta.read(old)?.let { newFiles[it.guid] }?.let { old to it } }.toMap()
}

class ImportOutcome internal constructor(staged: StagedImport, val removed: List<File>) {
    val targetDir: File = staged.targetDir
    val roots: List<File> = staged.roots
    val files: List<File> = staged.files
    val created: List<File> = staged.created
    val backups: Map<File, File> = staged.backups
    val previousEntry: LedgerEntry? = staged.previousEntry
    val replaced: Map<File, File> = staged.replaced
    internal val hashes: Map<File, String?> = staged.writes.hashes
    internal var metas: List<AssetMeta> = emptyList()
}

internal class StageWrites(val backupDir: File, val keptMetas: List<AssetMeta?>) {
    val created = ArrayList<File>()
    val backups = LinkedHashMap<File, File>()
    val hashes = LinkedHashMap<File, String?>()
}

internal class ImportLayout(val primary: File, val roots: List<File>, val destinations: List<File>, val material: File?)

class StoreImporter(
    projectDir: File,
    private val registry: AssetRegistry,
    private val clock: () -> Instant = Instant::now,
) {
    private val projectDir: File = projectDir.canonicalFile

    fun import(request: StoreImportRequest): ImportOutcome = commit(stage(request))

    fun stage(request: StoreImportRequest, earlierMetas: List<AssetMeta> = emptyList()): StagedImport {
        val details = request.details
        val ref = request.ref
        if (!details.license.isKnown) throw IOException("Unknown license for ${ref.sourceId}; import blocked")
        requireStagingInProject(request.stagingDir)

        val previous = AttributionLedger.load(projectDir).find(ref.providerId, ref.sourceId)
        val owned = previous?.folders.orEmpty().mapNotNull(::ledgerFolder).toSet()
        val backupDir = File(request.stagingDir.parentFile, "$BACKUP_PREFIX${clock().toEpochMilli()}")

        val sources = stagedSources(request)
        val layout = chooseLayout(request.plan, sources.map { it.second }, ref, owned)

        val oldFiles = owned.flatMap { root -> if (root.isDirectory) projectFilesIn(root) else listOfNotNull(root.takeIf { it.isFile }) }
        val destinations = layout.destinations + listOfNotNull(layout.material)
        val keptMetas = keptMetas(destinations, oldFiles, earlierMetas)
        val keptByFile = destinations.zip(keptMetas).toMap()
        val writes = StageWrites(backupDir, keptMetas)
        val files = ArrayList<File>()
        val toRemove = ArrayList<File>()
        try {
            sources.forEachIndexed { index, (staged, _) ->
                val dst = layout.destinations[index]
                write(dst, writes) { staged.copyTo(dst, overwrite = true) }
                files += dst
            }
            val byTarget = sources.map { it.second }.zip(layout.destinations).toMap()
            request.plan.material?.let { spec ->
                val dst = requireNotNull(layout.material) { "No material target" }
                val textures = spec.textures.mapValues { (_, path) ->
                    val texture = requireImported(path, byTarget)
                    keptByFile[texture]?.guid?.value ?: AssetPaths.projectReference(texture.absolutePath, projectDir)
                }
                write(dst, writes) { MaterialAsset(name = spec.name, textures = textures).save(dst) }
                files += dst
            }
            for (old in oldFiles) {
                if (files.any { it.canonicalFile == old.canonicalFile }) continue
                writes.backups[old] = backup(old, backupDir)
                toRemove += old
            }
        } catch (e: Exception) {
            rollbackStage(writes)
            backupDir.deleteRecursively()
            throw e
        }
        return StagedImport(request, layout, files, writes, toRemove, previous)
    }

    private fun stagedSources(request: StoreImportRequest): List<Pair<File, String>> = request.plan.entries.map { entry ->
        val target = StorePaths.safeRelative(entry.targetPath)?.takeIf { StoreFormats.isImportable(it) }
            ?: throw IOException("Not importable: ${entry.targetPath}")
        val staged = StorePaths.resolveInside(request.stagingDir, entry.stagedPath)?.takeIf { it.isFile }
            ?: throw IOException("Missing staged file: ${entry.stagedPath}")
        staged to target
    }

    private fun requireImported(path: String, byTarget: Map<String, File>): File =
        StorePaths.safeRelative(path)?.let { byTarget[it] }
            ?: throw IOException("Material texture is not imported: $path")

    fun commit(staged: StagedImport): ImportOutcome {
        val request = staged.request
        val ref = request.ref
        val details = request.details
        val removed = ArrayList<File>()
        val outcome = ImportOutcome(staged, removed)
        try {
            for (old in staged.toRemove) {
                refreshBackup(old, staged)
                registry.delete(old)
                removed += old
            }
            val metas = staged.files.zip(staged.writes.keptMetas) { file, kept ->
                tag(file, kept, ref, details.license)
            }
            val entry = LedgerEntry(
                assetIds = metas.map { it.guid.value },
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
            outcome.metas = metas
        } catch (e: Exception) {
            revert(outcome, ref)
            throw e
        }
        pruneBackups(request.stagingDir.parentFile)
        return outcome
    }

    fun discard(staged: StagedImport) {
        rollbackStage(staged.writes)
        staged.roots.forEach(::deleteEmptyDirs)
    }

    fun revert(outcome: ImportOutcome, ref: StoreAssetRef): List<File> {
        val kept = (outcome.created + outcome.backups.keys)
            .filter { it.isFile && Hashing.sha256(it) != outcome.hashes[it] }
            .toSet()
        outcome.created.filter { it !in kept }.forEach { registry.delete(it) }
        for ((file, backup) in outcome.backups) {
            if (file in kept || !backup.isFile) continue
            restore(file, backup)
            registry.register(file)
        }
        outcome.roots.forEach(::deleteEmptyDirs)
        val ledger = AttributionLedger.load(projectDir)
        val reverted = outcome.previousEntry?.let { ledger.upsert(it) } ?: ledger.remove(ref.providerId, ref.sourceId)
        if (kept.isEmpty()) AttributionLedger.save(projectDir, reverted)
        return kept.toList()
    }

    internal fun ledgerFolder(folder: String): File? {
        if (folder.isBlank()) return null
        val dir = StorePaths.resolveInside(projectDir, folder) ?: return null
        return dir.takeIf { candidate ->
            AssetFolder.entries.any { candidate.path.startsWith(ProjectLayout.typeDir(projectDir, it).canonicalFile.path + File.separator) }
        }
    }

    private fun chooseLayout(plan: ImportPlan, targets: List<String>, ref: StoreAssetRef, owned: Set<File>): ImportLayout {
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

    private fun folderFor(target: String): AssetFolder =
        AssetFolders.folderFor(File(target)) ?: AssetFolder.TEXTURES

    private fun isFree(root: File): Boolean = !root.exists() || (root.isDirectory && root.listFiles().isNullOrEmpty())

    private fun requireStagingInProject(stagingDir: File) {
        if (!StorePaths.isProjectStaging(projectDir, stagingDir)) {
            throw IOException("Staging folder is not in the open project: ${stagingDir.path}")
        }
    }

    private inline fun write(dst: File, writes: StageWrites, copy: () -> Unit) {
        if (dst !in writes.hashes) {
            if (dst.isFile) writes.backups[dst] = backup(dst, writes.backupDir) else writes.created += dst
        }
        dst.parentFile.mkdirs()
        writes.hashes[dst] = null
        copy()
        writes.hashes[dst] = Hashing.sha256(dst)
    }

    private fun refreshBackup(file: File, staged: StagedImport) {
        val backup = staged.backups[file] ?: return
        if (!file.isFile) return
        val outdated = !backup.isFile || Files.mismatch(file.toPath(), backup.toPath()) >= 0
        if (outdated) backup(file, staged.writes.backupDir) else backupSidecar(file, backup)
    }

    private fun backup(file: File, backupDir: File): File {
        val rel = StorePaths.relativeInside(projectDir, file) ?: throw IOException("Backup source is outside the project: ${file.path}")
        val copy = File(backupDir, rel)
        copy.parentFile.mkdirs()
        file.copyTo(copy, overwrite = true)
        backupSidecar(file, copy)
        return copy
    }

    private fun backupSidecar(file: File, copy: File) {
        AssetMeta.sidecarOf(file).takeIf { it.isFile }?.copyTo(AssetMeta.sidecarOf(copy), overwrite = true)
    }

    private fun restore(file: File, backup: File) {
        file.parentFile?.mkdirs()
        backup.copyTo(file, overwrite = true)
        val sidecarBackup = AssetMeta.sidecarOf(backup)
        if (sidecarBackup.isFile) sidecarBackup.copyTo(AssetMeta.sidecarOf(file), overwrite = true)
    }

    private fun rollbackStage(writes: StageWrites) {
        for ((file, written) in writes.hashes) {
            val editedSince = written != null && file.isFile && Hashing.sha256(file) != written
            if (editedSince) continue
            if (file in writes.created) {
                AssetMeta.sidecarOf(file).delete()
                file.delete()
            } else {
                writes.backups[file]?.takeIf { it.isFile }?.let { putBack(file, it) }
            }
        }
    }

    private fun putBack(file: File, backup: File) {
        if (AssetMeta.sidecarOf(file).isFile) backup.copyTo(file, overwrite = true) else restore(file, backup)
    }

    private fun pruneBackups(itemDir: File?) {
        val dirs = itemDir?.listFiles { f -> f.isDirectory && f.name.startsWith(BACKUP_PREFIX) }.orEmpty()
        dirs.sortedByDescending { it.name.removePrefix(BACKUP_PREFIX).toLongOrNull() ?: 0L }.drop(KEEP_BACKUPS).forEach { it.deleteRecursively() }
    }

    private fun keptMetas(destinations: List<File>, oldFiles: List<File>, earlier: List<AssetMeta>): List<AssetMeta?> {
        val targets = destinations.map { it.canonicalFile }.toSet()
        val dropped = oldFiles.filter { it.canonicalFile !in targets }.groupBy(::nameInAnyVersion)
        val added = destinations.filterNot { it.isFile }.groupBy(::nameInAnyVersion)
        return destinations.mapIndexed { index, file ->
            val name = nameInAnyVersion(file)
            when {
                file.isFile -> null
                index < earlier.size -> earlier[index]
                added[name]?.size == 1 -> dropped[name]?.singleOrNull()?.let(AssetMeta::read)
                else -> null
            }
        }
    }

    private fun nameInAnyVersion(file: File): String {
        val path = AssetMeta.read(file)?.settings?.get(SETTING_FILE)
            ?: StorePaths.relativeInside(projectDir, file)
            ?: file.path
        return "${AssetMeta.importerFor(file)}:${path.substringBeforeLast('.').replace(RESOLUTION, "").lowercase()}"
    }

    private fun tag(file: File, kept: AssetMeta?, ref: StoreAssetRef, license: LicenseInfo): AssetMeta {
        kept?.let { AssetMeta.write(file, it) }
        val id = registry.register(file)
        val meta = AssetMeta.read(file) ?: AssetMeta(guid = id, importer = AssetMeta.importerFor(file))
        val settings = meta.settings + mapOf(
            SETTING_PROVIDER to ref.providerId,
            SETTING_SOURCE_ID to ref.sourceId,
            SETTING_LICENSE to license.spdx,
            SETTING_FILE to (StorePaths.relativeInside(projectDir, file) ?: file.name),
        )
        return meta.copy(settings = settings).also { AssetMeta.write(file, it) }
    }

    private fun ndWarning(license: LicenseInfo, modifications: List<String>): List<String> =
        if (!license.derivatives && modifications.isNotEmpty()) listOf(ND_NOTE) else emptyList()

    private fun projectFilesIn(dir: File): List<File> =
        dir.walkTopDown().filter { it.isFile && !AssetMeta.isSidecar(it) }.toList()

    private fun deleteEmptyDirs(dir: File) {
        if (!dir.isDirectory) return
        dir.walkBottomUp().filter { it.isDirectory && it.listFiles()?.isEmpty() == true }.forEach { it.delete() }
    }

    companion object {
        const val SETTING_PROVIDER = "store.provider"
        const val SETTING_SOURCE_ID = "store.sourceId"
        const val SETTING_LICENSE = "store.license"
        const val SETTING_FILE = "store.file"
        const val ND_NOTE = "no-derivatives license: format conversion recorded"
        const val BACKUP_PREFIX = "backup-"
        const val KEEP_BACKUPS = 5
        private const val MAX_SLUG_TRIES = 1000
        private val RESOLUTION = Regex("""_\d+k(-(jpg|png))?(?=_|$)""", RegexOption.IGNORE_CASE)

        fun pruneAllBackups(projectDir: File) {
            val root = File(projectDir, "${StorePaths.PROJECT_HIDDEN_DIR}/${StorePaths.STAGING_DIR}")
            if (!root.isDirectory) return
            root.walkTopDown().filter { it.isDirectory && it.name.startsWith(BACKUP_PREFIX) }.toList().forEach { it.deleteRecursively() }
        }
    }
}
