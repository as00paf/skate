package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.defaults.EngineRoot
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.utils.Hashing
import java.io.File

class EngineAssetCopier(
    private val engineRoot: File = EngineRoot.dir,
    private val overriddenIn: (projectDir: File, logicalPaths: List<String>) -> Set<String> = overridesScan(engineRoot),
    private val transfer: (source: File, target: File) -> String = Hashing::copyWithSha256,
) {
    companion object {
        fun overridesScan(engineRoot: File): (File, List<String>) -> Set<String> = { projectDir, logicalPaths ->
            val projectResolver = EngineDefaultResolver(engineRoot) { projectDir }
            logicalPaths.filterTo(LinkedHashSet()) { projectResolver.overrideFile(it) != null }
        }
    }

    private val resolver = EngineDefaultResolver(engineRoot)

    data class Report(val copied: List<File>, val missing: List<String>)

    fun missingSources(entries: List<String> = EngineDefaults.CATALOG): List<String> =
        entries.filter { ref -> EngineDefaults.logicalPath(ref)?.let(resolver::engineFile) == null }

    fun copyEngineDefaults(projectDir: File, copyAll: Boolean = true): Result<Report> = runCatching {
        val entries = if (copyAll) EngineDefaults.CATALOG else EngineDefaults.ALWAYS_COPIED
        val logicalPaths = entries.mapNotNull(EngineDefaults::logicalPath).distinct()
        val overridden = overriddenIn(projectDir, logicalPaths)
        val copied = logicalPaths.filterNot(overridden::contains).mapNotNull { copyFile(projectDir, it) }
        val missing = missingSources(entries)
        if (missing.isNotEmpty()) throw IllegalStateException("Missing engine defaults (copied the other ${copied.size}): $missing")
        Report(copied, missing)
    }

    fun copy(projectDir: File, reference: String, projectResolver: EngineDefaultResolver = EngineDefaultResolver(engineRoot) { projectDir }): File? {
        val logical = EngineDefaults.logicalPath(reference) ?: return null
        if (resolver.engineFile(logical) == null) return null
        if (projectResolver.overrideFile(logical) != null) return null
        return copyFile(projectDir, logical)?.also { projectResolver.invalidate() }
    }

    private fun copyFile(projectDir: File, logical: String): File? {
        val source = resolver.engineFile(logical) ?: return null
        val target = freeTarget(File(ProjectLayout.assetsDir(projectDir), logical))
        target.parentFile.mkdirs()
        val sha256 = transfer(source, target)
        AssetMeta.write(target, AssetMeta(
            guid = AssetId.generate(),
            importer = AssetMeta.importerFor(target),
            settings = mapOf(EngineDefaults.META_SOURCE to logical, EngineDefaults.META_SHA256 to sha256),
        ))
        return target
    }

    fun replaceWithEngine(copy: File): Boolean {
        val meta = AssetMeta.read(copy) ?: return false
        val logical = meta.settings[EngineDefaults.META_SOURCE] ?: return false
        val source = resolver.engineFile(logical) ?: return false
        val sha256 = Hashing.copyWithSha256(source, copy)
        AssetMeta.write(copy, meta.copy(settings = meta.settings + (EngineDefaults.META_SHA256 to sha256)))
        return true
    }

    fun refreshUnchangedShaders(projectDir: File): List<File> {
        val projectResolver = EngineDefaultResolver(engineRoot) { projectDir }
        return EngineDefaults.Shaders.BASIC.mapNotNull { ref ->
            val logical = EngineDefaults.logicalPath(ref) ?: return@mapNotNull null
            val copy = projectResolver.overrideFile(logical) ?: return@mapNotNull null
            val meta = AssetMeta.read(copy) ?: return@mapNotNull null
            val copiedHash = meta.settings[EngineDefaults.META_SHA256] ?: return@mapNotNull null
            if (Hashing.sha256(copy) != copiedHash) return@mapNotNull null
            val engineBytes = resolver.engineFile(logical)?.readBytes() ?: return@mapNotNull null
            val engineHash = Hashing.sha256(engineBytes)
            if (engineHash == copiedHash) return@mapNotNull null
            copy.writeBytes(engineBytes)
            AssetMeta.write(copy, meta.copy(settings = meta.settings + (EngineDefaults.META_SHA256 to engineHash)))
            copy
        }
    }

    enum class CopyState { UNCHANGED, MODIFIED, UPDATE_AVAILABLE, MODIFIED_AND_UPDATED }

    data class CopyStatus(val reference: String, val file: File, val state: CopyState)

    fun copyStatuses(projectDir: File): List<CopyStatus> {
        val projectResolver = EngineDefaultResolver(engineRoot) { projectDir }
        return (EngineDefaults.CATALOG).mapNotNull { ref ->
            val logical = EngineDefaults.logicalPath(ref) ?: return@mapNotNull null
            val copy = projectResolver.overrideFile(logical) ?: return@mapNotNull null
            val copiedHash = AssetMeta.read(copy)?.settings?.get(EngineDefaults.META_SHA256) ?: return@mapNotNull null
            val modified = Hashing.sha256(copy) != copiedHash
            val updated = resolver.engineFile(logical)?.let { Hashing.sha256(it) != copiedHash } ?: false
            val state = when {
                modified && updated -> CopyState.MODIFIED_AND_UPDATED
                modified -> CopyState.MODIFIED
                updated -> CopyState.UPDATE_AVAILABLE
                else -> CopyState.UNCHANGED
            }
            CopyStatus(ref, copy, state)
        }
    }

    private fun freeTarget(target: File): File {
        if (!target.exists()) return target
        val ext = target.extension.let { if (it.isEmpty()) "" else ".$it" }
        val stem = target.nameWithoutExtension
        return generateSequence(1) { it + 1 }
            .map { n -> File(target.parentFile, if (n == 1) "$stem (engine)$ext" else "$stem (engine $n)$ext") }
            .first { !it.exists() }
    }
}
