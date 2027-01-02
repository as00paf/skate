package com.pafoid.skate.engine.assets.cpumesh

import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.pack.PackedGuids
import com.pafoid.skate.engine.assets.project.AssetPaths
import java.io.File

fun interface CpuMeshSource {
    fun load(reference: String): CpuMesh?

    companion object {
        val NONE = CpuMeshSource { error("no model mesh source is configured") }

        /** [localPath] turns a path into a file (an exported game extracts it). */
        fun of(resolve: (String) -> String?, localPath: (String) -> String = { it }, read: (String) -> CpuMesh = CpuMeshReader::read) =
            CpuMeshSource { reference -> read(localPath(resolve(reference) ?: error("unknown asset reference"))) }

        /**
         * References may be GUIDs, project-relative paths, `engine:` references, or the absolute path of a project file
         * or engine default, as loaded scenes hold them.
         */
        fun forRegistry(registry: AssetRegistry, paths: AssetPaths): CpuMeshSource = of(
            resolve = { reference ->
                val key = paths.relativize(reference)
                registry.resolve(key) ?: key.takeIf { File(registry.root, it).isFile }
                    ?: registry.scan().let { registry.resolve(key) }
            },
            localPath = paths::sourcePath,
        )

        fun forPack(paths: AssetPaths): CpuMeshSource {
            val table by lazy { PackedGuids.read(paths) }
            return of(resolve = { PackedGuids.resolve(table, it) }, localPath = paths::sourcePath)
        }
    }
}

/**
 * Process-wide LRU cache of CPU meshes for runtime fracture, bounded by [budgetBytes]. Failures are cached with their
 * reason until [invalidate]. Thread-safe; two workers asking for a new model at once may both read it.
 */
object ModelCpuMeshes {
    @Volatile
    var source: CpuMeshSource = CpuMeshSource.NONE
        set(value) {
            field = value
            clear()
        }

    var budgetBytes: Long = 16L * 1024 * 1024

    private val lock = Any()
    private val meshes = LinkedHashMap<String, CpuMesh>(16, 0.75f, true)
    private val failures = HashMap<String, String>()
    private var bytes = 0L

    val cachedBytes: Long get() = synchronized(lock) { bytes }

    /** Null when it cannot be read (see [failure]). */
    fun get(reference: String): CpuMesh? {
        if (reference.isBlank()) return null
        synchronized(lock) {
            meshes[reference]?.let { return it }
            if (reference in failures) return null
        }
        val loaded = try {
            source.load(reference) ?: error("not found")
        } catch (e: Exception) {
            synchronized(lock) { failures[reference] = e.message ?: e::class.simpleName.orEmpty() }
            return null
        }
        synchronized(lock) {
            meshes.put(reference, loaded)?.let { bytes -= it.sizeBytes }
            bytes += loaded.sizeBytes
            val it = meshes.entries.iterator()
            while (bytes > budgetBytes && meshes.size > 1 && it.hasNext()) {
                val oldest = it.next()
                if (oldest.key == reference) continue
                bytes -= oldest.value.sizeBytes
                it.remove()
            }
        }
        return loaded
    }

    fun failure(reference: String): String? = synchronized(lock) { failures[reference] }

    /** Call when the model file changed. */
    fun invalidate(reference: String) = synchronized(lock) {
        meshes.remove(reference)?.let { bytes -= it.sizeBytes }
        failures.remove(reference)
        Unit
    }

    fun clear() = synchronized(lock) {
        meshes.clear()
        failures.clear()
        bytes = 0
    }
}
