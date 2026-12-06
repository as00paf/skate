package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.assets.project.AssetPaths
import java.io.File

/**
 * The project's `.skanim` clips for the clip picker, by the name stored in each file. Files are re-read only when
 * they change and the folder is scanned at most every [rescanMillis].
 */
class ProjectClipScanner(private val rescanMillis: Long = 2000L, private val projectDir: () -> File?) {
    private val names = HashMap<String, Pair<Long, String>>()
    private var cached: List<ProjectClip> = emptyList()
    private var scannedAt = 0L
    private var scannedRoot: File? = null

    fun clips(now: Long = System.currentTimeMillis()): List<ProjectClip> {
        val root = projectDir()
        if (root == scannedRoot && now - scannedAt < rescanMillis) return cached
        scannedRoot = root
        scannedAt = now
        cached = root?.let { scan(it) } ?: emptyList()
        return cached
    }

    private fun scan(root: File): List<ProjectClip> {
        val assets = File(root, "Assets").takeIf { it.isDirectory } ?: return emptyList()
        return assets.walkTopDown()
            .filter { it.isFile && SkAnimFormat.isSkAnim(it.path) }
            .mapNotNull { f ->
                val key = f.absolutePath
                val name = names[key]?.takeIf { it.first == f.lastModified() }?.second
                    ?: runCatching { SkAnimFormat.decode(f.readText()).name }.getOrNull()?.also { names[key] = f.lastModified() to it }
                name?.let { ProjectClip(it, AssetPaths.relativize(f.absolutePath, root)) }
            }
            .sortedBy { it.name.lowercase() }
            .toList()
    }
}
