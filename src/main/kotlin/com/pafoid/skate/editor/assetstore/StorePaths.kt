package com.pafoid.skate.editor.assetstore

import com.pafoid.skate.editor.systems.EditorPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import java.io.File

object StorePaths {
    const val PROJECT_HIDDEN_DIR = ProjectLayout.HIDDEN_DIR
    const val STAGING_DIR = "cache/store"
    const val CACHE_DIR = "assetstore-cache"

    private val SEGMENT = Regex("""[A-Za-z0-9_][A-Za-z0-9_.-]*""")
    private const val RESERVED = "<>:\"/\\|?*"

    fun stagingDir(projectDir: File, providerId: String, sourceId: String, variantId: String): File =
        File(projectDir, "$PROJECT_HIDDEN_DIR/$STAGING_DIR/${requireSegment(providerId)}/${slug(sourceId)}/${slug(variantId)}")

    fun isProjectStaging(projectDir: File, stagingDir: File): Boolean {
        val root = File(projectDir, "$PROJECT_HIDDEN_DIR/$STAGING_DIR").canonicalFile
        return stagingDir.canonicalFile.path.startsWith(root.path + File.separator)
    }

    fun ensureHiddenDir(projectDir: File): File = ProjectLayout.ensureHiddenDir(projectDir)

    fun userCacheDir(): File = File(EditorPaths.dir, CACHE_DIR)

    fun slug(sourceId: String): String {
        val cleaned = sourceId.lowercase().replace(Regex("[^a-z0-9_-]+"), "_").trim('_')
        return cleaned.ifEmpty { "asset" }
    }

    fun isSafeSegment(segment: String): Boolean = segment != ".." && SEGMENT.matches(segment)

    fun isSafePathSegment(segment: String): Boolean =
        segment.isNotEmpty() && segment != "." && segment != ".." && segment.length <= 255 &&
            segment.none { it < ' ' || it in RESERVED } && !segment.endsWith(' ') && !segment.endsWith('.') && !segment.startsWith(' ')

    fun safeRelative(path: String): String? {
        val normalized = path.replace('\\', '/')
        if (normalized.isEmpty() || normalized.startsWith("/") || Regex("^[A-Za-z]:").containsMatchIn(normalized)) return null
        val segments = normalized.split('/').filter { it != "." }
        if (segments.isEmpty() || segments.any { !isSafePathSegment(it) }) return null
        return segments.joinToString("/")
    }

    fun relativeInside(root: File, file: File): String? {
        val base = root.canonicalFile
        val target = file.canonicalFile
        if (!target.path.startsWith(base.path + File.separator)) return null
        return target.relativeTo(base).invariantSeparatorsPath
    }

    fun resolveInside(root: File, relative: String): File? {
        val safe = safeRelative(relative) ?: return null
        val base = root.canonicalFile
        val file = File(base, safe).canonicalFile
        return file.takeIf { it.path.startsWith(base.path + File.separator) }
    }

    private fun requireSegment(segment: String): String =
        segment.also { require(isSafeSegment(it)) { "Unsafe folder name: $it" } }
}
