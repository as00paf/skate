package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.utils.Hashing
import java.io.File

class EngineAssetCopier(
    private val engineRoot: File = File(System.getProperty("user.dir")),
) {
    private val resolver = EngineDefaultResolver(engineRoot)

    data class Report(val copied: List<File>, val missing: List<String>)

    fun missingSources(entries: List<String> = EngineDefaults.CATALOG): List<String> =
        entries.filter { ref -> EngineDefaults.logicalPath(ref)?.let(resolver::engineFile) == null }

    fun copyEngineDefaults(projectDir: File, copyAll: Boolean = true): Result<Report> = runCatching {
        val entries = if (copyAll) EngineDefaults.CATALOG else EngineDefaults.ALWAYS_COPIED
        val projectResolver = EngineDefaultResolver(engineRoot) { projectDir }
        val copied = entries.mapNotNull { ref -> copy(projectDir, ref, projectResolver) }
        val missing = missingSources(entries)
        if (missing.isNotEmpty()) throw IllegalStateException("Missing engine defaults (copied the other ${copied.size}): $missing")
        Report(copied, missing)
    }

    /**
     * Copies one engine default into [projectDir] (also "Copy into project" later): returns the copy, or null when the
     * project already overrides it or the engine has no source.
     */
    fun copy(projectDir: File, reference: String, projectResolver: EngineDefaultResolver = EngineDefaultResolver(engineRoot) { projectDir }): File? {
        val logical = EngineDefaults.logicalPath(reference) ?: return null
        val source = resolver.engineFile(logical) ?: return null
        if (projectResolver.overrideFile(logical) != null) return null
        val target = freeTarget(File(ProjectLayout.assetsDir(projectDir), logical))
        target.parentFile.mkdirs()
        // Streamed: engine assets reach tens of MB, a whole-file array per copy is avoidable heap
        val sha256 = Hashing.copyWithSha256(source, target)
        AssetMeta.write(target, AssetMeta(
            guid = AssetId.generate(),
            importer = AssetMeta.importerFor(target),
            settings = mapOf(EngineDefaults.META_SOURCE to logical, EngineDefaults.META_SHA256 to sha256),
        ))
        projectResolver.invalidate()
        return target
    }

    /**
     * "Replace with engine version": overwrites the project copy [copy] with the engine's file and records the new
     * hash, so the copy reads as unchanged again.
     */
    fun replaceWithEngine(copy: File): Boolean {
        val meta = AssetMeta.read(copy) ?: return false
        val logical = meta.settings[EngineDefaults.META_SOURCE] ?: return false
        val source = resolver.engineFile(logical) ?: return false
        val sha256 = Hashing.copyWithSha256(source, copy)
        AssetMeta.write(copy, meta.copy(settings = meta.settings + (EngineDefaults.META_SHA256 to sha256)))
        return true
    }

    /**
     * Refreshes the project's **unchanged** basic shader copies whose engine shader changed (NQ7): they follow the
     * engine silently on project open.
     */
    fun refreshUnchangedShaders(projectDir: File): List<File> {
        val projectResolver = EngineDefaultResolver(engineRoot) { projectDir }
        return EngineDefaults.Shaders.BASIC.mapNotNull { ref ->
            val logical = EngineDefaults.logicalPath(ref) ?: return@mapNotNull null
            val copy = projectResolver.overrideFile(logical) ?: return@mapNotNull null
            val meta = AssetMeta.read(copy) ?: return@mapNotNull null
            val copiedHash = meta.settings[EngineDefaults.META_SHA256] ?: return@mapNotNull null
            if (Hashing.sha256(copy) != copiedHash) return@mapNotNull null // modified: an override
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

    /**
     * Every engine copy in [projectDir] with its state, for the Asset Browser badges and the "N engine defaults have
     * newer versions" notification.
     */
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
