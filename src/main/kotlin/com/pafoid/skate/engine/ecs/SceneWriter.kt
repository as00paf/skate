package com.pafoid.skate.engine.ecs

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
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

        /** Creates the folder, writes a sibling temp file and moves it over [file], so a crash never leaves half a scene. */
        fun writeAtomically(file: File, text: String) {
            val dir = file.absoluteFile.parentFile
            dir.mkdirs()
            val temp = File(dir, "${file.name}.tmp")
            temp.writeText(text)
            try {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (e: Exception) {
                temp.delete()
                throw e
            }
        }
    }
}
