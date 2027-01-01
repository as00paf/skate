package com.pafoid.skate.engine.assets.surface

import com.pafoid.skate.engine.assets.loading.AssetReloader
import com.pafoid.skate.engine.assets.loading.FileCheck
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import java.io.File

data class SurfaceFailure(val path: String, val reason: String)

/**
 * [current] maps ids to surfaces that add to or replace the built-ins; `SurfaceTypes` reads it first. The editor
 * reloads once the folder is stable for two checks. When two files define one id, the first by path wins.
 */
object ProjectSurfaces {
    @Volatile
    var current: Map<String, SurfaceType> = emptyMap()
        private set

    @Volatile
    var failures: List<SurfaceFailure> = emptyList()
        private set

    /** Grows on every reload, so users can drop what they cached. */
    @Volatile
    var version: Long = 0
        private set

    var pollIntervalMs: Long = 2000
    var clock: () -> Long = System::currentTimeMillis

    /** The project folder's path or the pack's resolver; [reset] drops it so a closed pack is not kept reachable. */
    internal var source: Any? = null
        private set
    private var stamps: Map<String, Pair<Long, Long>> = emptyMap()
    private var pending: Map<String, Pair<Long, Long>>? = null
    private val check = FileCheck<Map<String, Pair<Long, Long>>>()
    private var lastPoll = Long.MIN_VALUE

    fun find(id: String): SurfaceType? = current[id]

    fun load(files: List<Pair<String, String>>) {
        val surfaces = LinkedHashMap<String, SurfaceType>()
        val errors = ArrayList<SurfaceFailure>()
        for ((path, text) in files.sortedBy { it.first }) {
            val surface = try {
                SurfaceAsset.decode(text).toSurface()
            } catch (e: IllegalArgumentException) {
                errors += SurfaceFailure(path, e.message ?: "invalid")
                continue
            }
            if (surface.id in surfaces) errors += SurfaceFailure(path, "surface \"${surface.id}\" is already defined by another file")
            else surfaces[surface.id] = surface
        }
        current = surfaces
        failures = errors
        version++
    }

    /**
     * True when it was reloaded. [runCheck] may take the search for changed files to a worker; a later call reloads.
     */
    @Synchronized
    fun sync(paths: AssetPaths, runCheck: (() -> Unit) -> Unit = { it() }): Boolean {
        val root = paths.projectRoot
        val pack = paths.pack?.takeIf { root == null && it.initialized }
        val key: Any? = root?.absolutePath ?: pack
        if (key == source) return root != null && reloadChanged(root, runCheck)
        source = key
        pending = null
        check.drop()
        lastPoll = clock()
        stamps = root?.let(::stampsOf).orEmpty()
        val files = root?.let(::readFolder) ?: pack?.let { readPack(paths) }
        val reloads = files != null || current.isNotEmpty() || failures.isNotEmpty()
        if (reloads) load(files.orEmpty())
        return reloads
    }

    private fun reloadChanged(root: File, runCheck: (() -> Unit) -> Unit): Boolean {
        val now = clock()
        if (AssetReloader.isPollDue(lastPoll, now, pollIntervalMs)) {
            lastPoll = now
            check.start(runCheck) { stampsOf(root) }
        }
        val seen = check.take() ?: return false
        val settled = seen != stamps && seen == pending
        pending = seen.takeIf { it != stamps && !settled }
        if (settled) {
            stamps = seen
            load(readFolder(root))
        }
        return settled
    }

    /** Reads the files again now, rather than once they are stable. */
    @Synchronized
    fun reload(paths: AssetPaths) {
        source = null
        sync(paths)
    }

    /** The next [sync] reloads. */
    @Synchronized
    fun reset() {
        source = null; stamps = emptyMap(); pending = null; lastPoll = Long.MIN_VALUE; check.drop()
        current = emptyMap(); failures = emptyList(); version++
    }

    private fun files(root: File): List<File> = File(root, ProjectLayout.ASSETS_DIR).walkTopDown()
        .onEnter { !it.name.startsWith(".") }
        .filter { it.isFile && it.extension.equals(SurfaceAsset.EXTENSION, ignoreCase = true) }
        .toList()

    private fun stampsOf(root: File): Map<String, Pair<Long, Long>> =
        files(root).associate { it.path to (it.lastModified() to it.length()) }

    private fun readFolder(root: File): List<Pair<String, String>> = files(root).mapNotNull { file ->
        runCatching { file.relativeTo(root).invariantSeparatorsPath to file.readText() }.getOrNull()
    }

    private fun readPack(paths: AssetPaths): List<Pair<String, String>> =
        paths.packedFiles(ProjectLayout.ASSETS_DIR).filter { it.endsWith(".${SurfaceAsset.EXTENSION}", ignoreCase = true) }
            .mapNotNull { path -> paths.readText(path)?.let { path to it } }
}
