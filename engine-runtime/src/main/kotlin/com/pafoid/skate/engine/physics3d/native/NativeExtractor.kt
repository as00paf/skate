package com.pafoid.skate.engine.physics3d.native

import com.pafoid.skate.engine.utils.Hashing
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * Installs into `<root>/<name>-<content hash>/` via an atomic move, so concurrent processes never see a half-written
 * file. A good copy is never replaced or deleted: another process may have it loaded (Windows locks loaded DLLs).
 */
internal object NativeExtractor {
    private const val HASH_HEX_CHARS = 16

    /** Folder for [bytes] of library [name] under [root]: the name plus a prefix of the content's SHA-256. */
    fun versionDir(root: File, name: String, bytes: ByteArray): File = File(root, "$name-${hashOf(bytes)}")

    /** Returns the installed file holding exactly [bytes], extracting it only when no identical copy exists. */
    fun install(root: File, name: String, fileName: String, bytes: ByteArray): File {
        val dir = versionDir(root, name, bytes)
        val target = File(dir, fileName)
        if (contentOf(target).contentEquals(bytes)) return target

        Files.createDirectories(dir.toPath())
        val temp = Files.createTempFile(dir.toPath(), "$fileName.", ".tmp")
        try {
            Files.write(temp, bytes)
            putInPlace(temp, target, bytes)
        } finally {
            Files.deleteIfExists(temp)
        }
        return target
    }

    /**
     * Returns once [target] holds [bytes], from [temp] or from another process. On Windows a file that is being
     * replaced is briefly locked, or reported as missing or empty, so one failed look or move proves nothing: both are
     * repeated for ~1 s.
     */
    private fun putInPlace(temp: Path, target: File, bytes: ByteArray) {
        var refused: IOException? = null
        repeat(ATTEMPTS) {
            val current = contentOf(target)
            if (current.contentEquals(bytes)) return
            try {
                if (Files.exists(temp)) move(temp, target, replace = current != null)
            } catch (e: IOException) {
                refused = e
            }
            if (contentOf(target).contentEquals(bytes)) return
            Thread.sleep(RETRY_MS)
        }
        throw IllegalStateException("installed native $target does not match the bundled binary", refused)
    }

    private fun move(temp: Path, target: File, replace: Boolean) {
        if (replace) {
            Files.move(temp, target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } else {
            Files.move(temp, target.toPath())
        }
    }

    /**
     * The bytes of [file], or null when it cannot be read now. Reads through one handle: attributes such as the length
     * can be wrong while the file is being replaced.
     */
    private fun contentOf(file: File): ByteArray? = try {
        Files.readAllBytes(file.toPath())
    } catch (e: IOException) {
        null
    }

    private const val ATTEMPTS = 50
    private const val RETRY_MS = 20L

    private fun hashOf(bytes: ByteArray): String = Hashing.sha256(bytes).take(HASH_HEX_CHARS)
}
