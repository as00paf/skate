package com.pafoid.skate.engine.assets.serialization

import java.io.File
import java.nio.file.AccessDeniedException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID

/** The first try plus one retry per entry, about 0.6 s in all. */
internal val REPLACE_RETRY_DELAYS_MS = longArrayOf(20, 40, 80, 160, 320)

/**
 * Temp file then rename, so readers never see a partial file. Each write has its own temp file, so several threads or
 * processes can write one [target] at once: the last rename wins.
 */
fun writeAtomically(target: File, bytes: ByteArray) {
    val dir = target.absoluteFile.parentFile
    dir.mkdirs()
    val temp = File(dir, "${target.name}.${UUID.randomUUID()}.tmp")
    try {
        temp.writeBytes(bytes)
        replaceWithRetry(temp, target)
    } finally {
        temp.delete()
    }
}

/**
 * Moves [temp] over [target]. On Windows the replace fails while another process (an antivirus, the indexer, an
 * editor, a second engine) has [target] open without sharing delete, so a failed replace is retried after each of
 * [REPLACE_RETRY_DELAYS_MS]; the last attempt's error is thrown. The caller deletes [temp] after a failure.
 */
fun replaceWithRetry(
    temp: File,
    target: File,
    move: (Path, Path) -> Unit = ::replace,
    sleep: (Long) -> Unit = Thread::sleep,
) {
    val retries = REPLACE_RETRY_DELAYS_MS.iterator()
    while (true) {
        try {
            move(temp.toPath(), target.toPath())
            return
        } catch (e: NoSuchFileException) {
            throw e
        } catch (e: FileSystemException) {
            if (!retries.hasNext()) throw e
            sleep(retries.nextLong())
        }
    }
}

/** Why a write failed, in words: a [FileSystemException] often carries only the two paths. */
fun writeFailureReason(error: Throwable): String = when {
    error is AccessDeniedException -> "access denied (the file is read-only, or another program has it open)"
    error is FileSystemException && error.reason != null -> error.reason
    else -> error.message ?: error.javaClass.simpleName
}

private fun replace(from: Path, to: Path) {
    try {
        Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    } catch (_: AtomicMoveNotSupportedException) {
        Files.move(from, to, StandardCopyOption.REPLACE_EXISTING)
    }
}
