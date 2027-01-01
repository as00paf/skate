package com.pafoid.skate.engine.assets.defaults

import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.utils.Hashing
import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves `engine:` references to files: a project override (a file whose `.meta` `engine.source` names the logical
 * path, wherever it moved; an unchanged shader copy is not one), else for a sound the project's file at the same path
 * (`Assets/Sounds/...`), else `<engineRoot>/assets/<path>`, else the classpath copy extracted to a temp folder. The
 * override index is rebuilt lazily when an indexed file is gone or after [invalidate]; sounds at the engine's path are
 * looked up each time.
 */
class EngineDefaultResolver(
    private val engineRoot: File = EngineRoot.dir,
    private val projectRoot: () -> File? = { null },
) {
    private class Override(val file: File, val copySha256: String?)

    @Volatile
    private var index: Map<String, Override>? = null
    @Volatile
    private var indexedRoot: File? = null
    private val extracted = ConcurrentHashMap<String, File>()
    private val extractDir: File by lazy { Files.createTempDirectory("skate-engine-defaults").toFile().also { it.deleteOnExit() } }

    val engineAssetsDir: File get() = File(engineRoot, EngineDefaults.REPO_ASSETS_DIR)

    /** Call after a copy was added or a sidecar edited. */
    @Synchronized
    fun invalidate() {
        index = null
    }

    fun resolve(reference: String): File? {
        val logical = EngineDefaults.logicalPath(reference) ?: return null
        override(logical)?.let { return it }
        return engineFile(logical)
    }

    /** Ignores overrides. */
    fun engineFile(logicalPath: String): File? {
        File(engineAssetsDir, logicalPath).takeIf { it.isFile }?.let { return it.absoluteFile }
        val resource = EngineDefaults.classpathResource(logicalPath) ?: return null
        return extracted[resource] ?: extract(resource)
    }

    /** Null for an unchanged shader copy, which follows the engine. */
    fun override(logicalPath: String): File? {
        val entry = entry(logicalPath) ?: return null
        if (logicalPath.startsWith("Shaders/") && entry.copySha256 != null && Hashing.sha256(entry.file) == entry.copySha256) {
            return null
        }
        return entry.file
    }

    fun overrideFile(logicalPath: String): File? = entry(logicalPath)?.file

    private fun entry(logicalPath: String): Override? {
        var entry = overrides()[logicalPath]
        if (entry != null && !entry.file.isFile) {
            invalidate()
            entry = overrides()[logicalPath]
        }
        return entry?.takeIf { it.file.isFile }
            ?: projectRoot()?.let { soundAtEnginePath(it.absoluteFile, logicalPath) }?.let { Override(it, null) }
    }

    fun referenceFor(file: File): String? {
        val abs = file.absoluteFile.normalize()
        val engineDir = engineAssetsDir.absoluteFile.normalize()
        if (abs.startsWith(engineDir) && abs != engineDir) return EngineDefaults.reference(abs.relativeTo(engineDir).invariantSeparatorsPath)
        extracted.entries.firstOrNull { it.value.absoluteFile.normalize() == abs }?.let { (resource, _) ->
            return EngineDefaults.CATALOG.plus(EngineDefaults.Shaders.INTERNAL).firstOrNull { ref ->
                EngineDefaults.classpathResource(ref.removePrefix(EngineDefaults.PREFIX)) == resource
            }
        }
        return overrides().entries.firstOrNull { it.value.file.absoluteFile.normalize() == abs }?.key?.let(EngineDefaults::reference)
    }

    @Synchronized
    private fun overrides(): Map<String, Override> {
        val root = projectRoot()?.absoluteFile
        if (root != indexedRoot) {
            indexedRoot = root
            index = null
        }
        index?.let { return it }
        return scan(root).also { index = it }
    }

    private fun scan(root: File?): Map<String, Override> {
        val assets = root?.let { ProjectLayout.assetsDir(it) }?.takeIf { it.isDirectory } ?: return emptyMap()
        val found = LinkedHashMap<String, Override>()
        assets.walkTopDown()
            .onEnter { it == assets || !it.name.startsWith(".") }
            .filter { it.isFile && AssetMeta.isSidecar(it) }
            .sortedBy { it.invariantSeparatorsPath } // duplicates: the first by path wins
            .forEach { sidecar ->
                val meta = runCatching { AssetMeta.decode(sidecar.readText()) }.getOrNull() ?: return@forEach
                val logical = meta.settings[EngineDefaults.META_SOURCE] ?: return@forEach
                val file = File(sidecar.parentFile, sidecar.name.removeSuffix(".${AssetMeta.EXTENSION}"))
                if (file.isFile && logical !in found) found[logical] = Override(file.absoluteFile, meta.settings[EngineDefaults.META_SHA256])
            }
        return found
    }

    private fun extract(resource: String): File? {
        val bytes = EngineDefaultResolver::class.java.getResourceAsStream(resource)?.use { it.readBytes() } ?: return null
        val target = File(extractDir, resource.trimStart('/'))
        target.parentFile.mkdirs()
        target.writeBytes(bytes)
        target.deleteOnExit()
        extracted[resource] = target
        return target
    }
}

private const val SOUNDS_DIR = "Sounds/"

/** A copy of another engine file is that file's override, not this one's. */
private fun soundAtEnginePath(projectRoot: File, logicalPath: String): File? =
    File(ProjectLayout.assetsDir(projectRoot), logicalPath)
        .takeIf { logicalPath.startsWith(SOUNDS_DIR) && it.isFile }
        ?.takeIf { file ->
            val settings = runCatching { AssetMeta.read(file) }.getOrNull()?.settings.orEmpty()
            settings.getOrDefault(EngineDefaults.META_SOURCE, logicalPath) == logicalPath
        }
