package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.CaptureOps
import com.pafoid.skate.engine.assets.project.ProjectLayout
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.COPY_ATTRIBUTES
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlin.io.path.createTempDirectory

/**
 * The project's files before a run, to put them back after a dry run or a failed batch. Skipping
 * the session's save is not enough: some operations write their file themselves (`scene.create` its `.scene`,
 * `terrain.stroke` its `.skterrain`, `material.saveFile` its `.skmat`). [restore] deletes the files the run added and
 * copies back the ones it changed.
 *
 * Outputs are not the project's and are left alone: `Builds/`, `Captures/`, `.skate/` (caches, the play build) and
 * `.git/`. Imported media (models, images, sounds, fonts) and files over [MAX_BACKUP_FILE] bytes are not copied:
 * operations do not rewrite them, and one that did is reported by [restore] instead of put back.
 */
internal class ProjectRollback private constructor(
    private val root: File,
    private val stamps: Map<String, Stamp>,
    private val dirs: Set<String>,
    private val backup: File,
    private val backedUp: Set<String>,
) {
    private data class Stamp(val size: Long, val modified: Long)

    /** What [restore] did, as project-relative paths. */
    data class Result(val deleted: List<String>, val restored: List<String>, val notRestored: List<String>) {
        val isEmpty: Boolean get() = deleted.isEmpty() && restored.isEmpty() && notRestored.isEmpty()
    }

    /** Puts the files back as [take] found them, then drops the copies. */
    fun restore(): Result {
        val deleted = ArrayList<String>()
        val restored = ArrayList<String>()
        val notRestored = ArrayList<String>()
        try {
            val now = scan(root)
            (now.files.keys - stamps.keys).sorted().forEach { path ->
                if (File(root, path).delete()) deleted += path else notRestored += path
            }
            // Deepest first, so a new folder holding only new folders goes too.
            (now.dirs - dirs).sortedByDescending { it.length }.forEach { File(root, it).delete() }
            stamps.toSortedMap().forEach { (path, before) ->
                if (now.files[path] == before) return@forEach
                if (path !in backedUp) {
                    notRestored += path
                    return@forEach
                }
                val target = File(root, path)
                runCatching {
                    target.parentFile.mkdirs()
                    val from = File(backup, path).toPath()
                    Files.copy(from, target.toPath(), REPLACE_EXISTING, COPY_ATTRIBUTES)
                }.onSuccess { restored += path }.onFailure { notRestored += path }
            }
        } finally {
            discard()
        }
        return Result(deleted, restored, notRestored)
    }

    /** Drops the copies; the run's files stay. */
    fun discard() {
        backup.deleteRecursively()
    }

    private class Scan(val files: Map<String, Stamp>, val dirs: Set<String>)

    companion object {
        const val MAX_BACKUP_FILE = 64L * 1024 * 1024

        private val SKIPPED_DIRS =
            setOf(ProjectLayout.BUILDS_DIR, CaptureOps.CAPTURES_DIR, ProjectLayout.HIDDEN_DIR, ".git")
        private val MEDIA = setOf(
            "fbx", "glb", "gltf", "obj", "bin", "dae", "blend",
            "png", "jpg", "jpeg", "tga", "bmp", "hdr", "exr", "dds", "ktx", "ktx2", "webp",
            "wav", "mp3", "ogg", "flac", "ttf", "otf", "mp4", "avi",
        )

        /** [take] of [root] when [needed], else null. */
        fun takeIf(needed: Boolean, root: () -> File): ProjectRollback? = if (needed) take(root()) else null

        /** Records [root]'s files and copies the ones [restore] can put back. */
        fun take(root: File): ProjectRollback {
            val dir = root.absoluteFile.normalize()
            val scan = scan(dir)
            val backup = createTempDirectory("skate-rollback").toFile()
            val backedUp = HashSet<String>()
            scan.files.forEach { (path, stamp) ->
                val media = path.substringAfterLast('.', "").lowercase() in MEDIA
                if (stamp.size > MAX_BACKUP_FILE || media) return@forEach
                runCatching {
                    val copy = File(backup, path).apply { parentFile.mkdirs() }
                    Files.copy(File(dir, path).toPath(), copy.toPath(), COPY_ATTRIBUTES)
                }.onSuccess { backedUp += path }
            }
            return ProjectRollback(dir, scan.files, scan.dirs, backup, backedUp)
        }

        private fun scan(root: File): Scan {
            val files = HashMap<String, Stamp>()
            val dirs = HashSet<String>()
            fun walk(dir: File, prefix: String) {
                dir.listFiles().orEmpty().forEach { f ->
                    val path = prefix + f.name
                    when {
                        f.isDirectory -> if (prefix.isNotEmpty() || f.name !in SKIPPED_DIRS) {
                            dirs += path
                            walk(f, "$path/")
                        }
                        f.isFile -> files[path] = Stamp(f.length(), f.lastModified())
                    }
                }
            }
            walk(root, "")
            return Scan(files, dirs)
        }
    }
}
