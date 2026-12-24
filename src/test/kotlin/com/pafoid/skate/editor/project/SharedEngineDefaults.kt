package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.utils.Hashing
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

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

    @Volatile
    var engineCopies = 0
        private set

    fun copier(engineRoot: File = File(System.getProperty("user.dir"))) =
        EngineAssetCopier(engineRoot, transfer = ::transfer)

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
        val file = File(cacheDir, "${next++}-${source.name}")
        val sha256 = Hashing.copyWithSha256(source, file)
        engineCopies++
        return Entry(file, sha256, file.length(), file.lastModified())
    }
}
