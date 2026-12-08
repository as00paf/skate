package com.pafoid.skate.engine.assets.surface

import com.pafoid.skate.engine.assets.loading.AssetReloader
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import java.io.File

/** A `.sksurface` that could not be used, and why. */
data class SurfaceFailure(val path: String, val reason: String)

/**
 * The open project's surfaces (AST-57): every `.sksurface` under `Assets/`, in the project folder (editor) or the pack
 * (exported game). [current] maps ids to surfaces that add to or replace the built-ins; `SurfaceTypes` reads it first.
 *
 * [sync] (called by `AssetsManager.pollHotReload`) reloads everything when the project or pack changes, and in the
 * editor when a file is added, changed or removed, once the folder has been stable for two checks. When two files
 * define one id, the first by path wins and the other is a [failures] entry.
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

    /** Milliseconds between checks of the editor's files. */
    var pollIntervalMs: Long = 2000
    var clock: () -> Long = System::currentTimeMillis

    private var source: Any? = null
    private var stamps: Map<String, Pair<Long, Long>> = emptyMap()
    private var pending: Map<String, Pair<Long, Long>>? = null
    private var lastPoll = Long.MIN_VALUE

    fun find(id: String): SurfaceType? = current[id]

    /** Replaces [current] with the surfaces of [files] (path to text), in path order. */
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

    /** Brings [current] in line with [paths]' project or pack; true when it was reloaded. */
    @Synchronized
    fun sync(paths: AssetPaths): Boolean {
        val root = paths.projectRoot
        val pack = paths.pack?.takeIf { root == null && it.initialized }
        val key: Any? = root?.absolutePath ?: pack
        if (key != source) {
            source = key
            pending = null
            lastPoll = clock()
            return when {
                root != null -> { stamps = stampsOf(root); load(readFolder(root)); true }
                pack != null -> { stamps = emptyMap(); load(readPack(paths)); true }
                else -> { stamps = emptyMap(); val had = current.isNotEmpty() || failures.isNotEmpty(); if (had) load(emptyList()); had }
            }
        }
        if (root == null) return false
        val now = clock()
        if (!AssetReloader.isPollDue(lastPoll, now, pollIntervalMs)) return false
        lastPoll = now
        val seen = stampsOf(root)
        if (seen == stamps) { pending = null; return false }
        if (seen != pending) { pending = seen; return false }
        stamps = seen
        pending = null
        load(readFolder(root))
        return true
    }

    /** Forgets the project (tests, project close); the next [sync] reloads. */
    @Synchronized
    fun reset() {
        source = null; stamps = emptyMap(); pending = null; lastPoll = Long.MIN_VALUE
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
