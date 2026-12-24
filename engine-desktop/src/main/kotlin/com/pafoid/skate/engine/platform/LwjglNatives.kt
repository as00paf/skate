package com.pafoid.skate.engine.platform

import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.StandardOpenOption

/**
 * Where LWJGL unpacks its libraries. Its default is one temp folder shared by every process, and when two processes
 * race there it falls back to `.lwjgl/` in the working directory: the project or the game's folder. Each process gets
 * a folder of its own under the per-user natives folder instead, reused by a later process once it has exited.
 */
object LwjglNatives {
    const val PATH_PROPERTY = "org.lwjgl.system.SharedLibraryExtractPath"
    const val DIRECTORY_PROPERTY = "org.lwjgl.system.SharedLibraryExtractDirectory"

    /** LWJGL puts a dot before it in the working directory, so its last resort is `.skate/`, which projects ignore. */
    private const val FALLBACK_DIRECTORY = "skate/lwjgl"
    private const val MAX_FOLDERS = 64

    class Claim(val dir: File, internal val lock: FileLock)

    /** Held until the process exits. */
    private var claim: Claim? = null

    /** Call first in `main`: LWJGL reads the properties once. Values the user passed with `-D` win. */
    @Synchronized
    fun prepare() {
        if (System.getProperty(DIRECTORY_PROPERTY) == null) System.setProperty(DIRECTORY_PROPERTY, FALLBACK_DIRECTORY)
        if (System.getProperty(PATH_PROPERTY) != null) return
        claim = claimFolder(File(NativeLibraryLoader.nativesDir(), "lwjgl"))?.also {
            System.setProperty(PATH_PROPERTY, it.dir.absolutePath)
        }
    }

    /** The first numbered folder of [root] no running process holds, or null when [root] cannot be written. */
    internal fun claimFolder(root: File): Claim? = try {
        (0 until MAX_FOLDERS).firstNotNullOfOrNull { index ->
            val dir = File(root, index.toString())
            Files.createDirectories(dir.toPath())
            tryLock(File(dir, ".lock"))?.let { Claim(dir, it) }
        }
    } catch (_: IOException) {
        null
    }

    private fun tryLock(file: File): FileLock? {
        val channel = FileChannel.open(file.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
        val lock = try {
            channel.tryLock()
        } catch (_: OverlappingFileLockException) {
            null
        }
        if (lock == null) channel.close()
        return lock
    }
}
