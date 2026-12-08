package com.pafoid.skate.engine.assets.cpumesh

import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.pack.PackedGuids
import com.pafoid.skate.engine.assets.project.AssetPaths
import java.io.File

/**
 * Where [ModelCpuMeshes] reads models: a reference (an asset GUID, or a path) becomes a model file on disk. Null, or a
 * throw with the reason, when it cannot.
 */
fun interface CpuMeshSource {
    fun load(reference: String): CpuMesh?

    companion object {
        val NONE = CpuMeshSource { error("no model mesh source is configured") }

        /** [resolve] turns a reference into a path, [localPath] that path into a file (an exported game extracts it). */
        fun of(resolve: (String) -> String?, localPath: (String) -> String = { it }, read: (String) -> CpuMesh = CpuMeshReader::read) =
            CpuMeshSource { reference -> read(localPath(resolve(reference) ?: error("unknown asset reference"))) }

        /**
         * The editor: references (GUIDs, project-relative paths, or absolute paths inside the project, as loaded scenes
         * hold them) resolve through the project's [registry]; files are read from the project folder.
         */
        fun forRegistry(registry: AssetRegistry): CpuMeshSource = of(
            resolve = { reference ->
                val key = AssetPaths.relativize(reference, registry.root)
                registry.resolve(key) ?: registry.scan().let { registry.resolve(key) }
            },
            localPath = { File(registry.root, it).path },
        )

        /** An exported game: GUIDs resolve through the pack's GUID table, the model is extracted from the pack. */
        fun forPack(paths: AssetPaths): CpuMeshSource {
            val table by lazy { PackedGuids.read(paths) }
            return of(resolve = { PackedGuids.resolve(table, it) }, localPath = paths::localPath)
        }
    }
}

/**
 * Process-wide cache of models' CPU meshes (PHY-29 slice 29m, AST-63), for runtime fracture: each model is read once
 * and shared. Least recently used meshes are dropped past [budgetBytes] (16 MB). Failures are cached too, with their
 * reason, until [invalidate]. Safe from worker threads; two workers asking for a new model at once may both read it.
 *
 * The host sets [source]: the editor from the open project's registry, an exported game from its pack.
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

    /** Bytes held by the cached meshes. */
    val cachedBytes: Long get() = synchronized(lock) { bytes }

    /** The CPU mesh of the model [reference] names, or null when it cannot be read (see [failure]). */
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

    /** Why [reference] could not be read, or null when it was not tried or loaded. */
    fun failure(reference: String): String? = synchronized(lock) { failures[reference] }

    /** Forgets [reference] so the next [get] reads it again (the model file changed). */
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
