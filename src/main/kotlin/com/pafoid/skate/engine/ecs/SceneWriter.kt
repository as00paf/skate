package com.pafoid.skate.engine.ecs

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Writes encoded scene files off the main thread (ECS-25, QA-19 rule 10). One worker thread runs the writes in the
 * order they were queued, so two saves of one scene land in that order. [flush] waits for every queued write.
 */
class SceneWriter(private val write: (File, String) -> Unit = ::writeAtomically) {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { task ->
        Thread(task, THREAD_NAME).apply { isDaemon = true }
    }

    /** Queues [text] to be written to [file]; the future fails with the write's error. */
    fun submit(file: File, text: String): CompletableFuture<Unit> =
        CompletableFuture.supplyAsync({ write(file, text) }, executor)

    /** Blocks until every write queued before this call has finished (project close, shutdown, tests). */
    fun flush() {
        CompletableFuture.runAsync({}, executor).join()
    }

    companion object {
        const val THREAD_NAME = "scene-writer"

        /** Waits between replace attempts (ECS-47): the first try plus one retry per entry, about 0.6 s in all. */
        internal val RETRY_DELAYS_MS = longArrayOf(20, 40, 80, 160, 320)

        /**
         * Creates the folder, writes a sibling temp file and moves it over [file], so a crash never leaves half a scene.
         * On Windows the replace fails while another process (an antivirus, the indexer, an editor) has [file] open
         * without sharing delete, so a failed replace is retried after each of [RETRY_DELAYS_MS] (ECS-47). The temp
         * file is deleted only once the last attempt failed, and that attempt's error is thrown.
         */
        fun writeAtomically(file: File, text: String) = writeAtomically(file, text, ::replace, Thread::sleep)

        internal fun writeAtomically(file: File, text: String, move: (Path, Path) -> Unit, sleep: (Long) -> Unit) {
            val dir = file.absoluteFile.parentFile
            dir.mkdirs()
            val temp = File(dir, "${file.name}.tmp")
            temp.writeText(text)
            var attempt = 0
            while (true) {
                try {
                    move(temp.toPath(), file.toPath())
                    return
                } catch (e: FileSystemException) {
                    if (e is NoSuchFileException || attempt >= RETRY_DELAYS_MS.size) {
                        temp.delete()
                        throw e
                    }
                    sleep(RETRY_DELAYS_MS[attempt++])
                } catch (e: Exception) {
                    temp.delete()
                    throw e
                }
            }
        }

        private fun replace(from: Path, to: Path) {
            try {
                Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(from, to, StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }
}
