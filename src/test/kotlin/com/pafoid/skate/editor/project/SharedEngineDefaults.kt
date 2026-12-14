package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.utils.Hashing
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * One read-only copy of each engine default per test JVM. A new project normally copies and hashes the
 * whole catalog (hundreds of MB); with [copier] each file is copied and hashed once, then hard-linked into every
 * project that asks for it (a plain copy where the file system has no links).
 *
 * The cache is not shared mutable state: a cached file whose size or time changed since it was cached (a test wrote
 * into its project copy in place) is copied again from the engine before the next project gets it.
 */
object SharedEngineDefaults {
    private class Entry(val file: File, val sha256: String, val size: Long, val modified: Long) {
        fun intact() = file.isFile && file.length() == size && file.lastModified() == modified
    }

    private val cacheDir: File by lazy {
        kotlin.io.path.createTempDirectory("skate-engine-defaults").toFile().also { dir ->
            Runtime.getRuntime().addShutdownHook(Thread { runCatching { dir.deleteRecursively() } })
        }
    }
    private val entries = HashMap<String, Entry>()
    private var next = 0

    /** Copies from the engine into the cache: one per engine file, plus one per refresh. */
    @Volatile
    var engineCopies = 0
        private set

    /** An [EngineAssetCopier] for the engine at [engineRoot] whose copies come from this cache. */
    fun copier(engineRoot: File = File(System.getProperty("user.dir"))) =
        EngineAssetCopier(engineRoot, transfer = ::transfer)

    /** Writes [source] to [target] as [EngineAssetCopier] does, and returns the source's SHA-256. */
    @Synchronized
    fun transfer(source: File, target: File): String {
        val key = source.canonicalPath
        val entry = entries[key]?.takeIf { it.intact() } ?: cache(source).also { entries[key] = it }
        target.parentFile?.mkdirs()
        Files.deleteIfExists(target.toPath())
        try {
            Files.createLink(target.toPath(), entry.file.toPath())
        } catch (e: IOException) {
            Files.copy(entry.file.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (e: UnsupportedOperationException) {
            Files.copy(entry.file.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        return entry.sha256
    }

    private fun cache(source: File): Entry {
        // A fresh name per copy: links made from a changed copy keep the old file, the cache moves on to a new one.
        val file = File(cacheDir, "${next++}-${source.name}")
        val sha256 = Hashing.copyWithSha256(source, file)
        engineCopies++
        return Entry(file, sha256, file.length(), file.lastModified())
    }
}
