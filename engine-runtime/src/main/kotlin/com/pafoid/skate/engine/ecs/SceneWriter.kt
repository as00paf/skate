package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.assets.serialization.replaceWithRetry
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** One worker thread runs the writes in the order they were queued, so two saves of one scene land in that order. */
class SceneWriter(private val write: (File, String) -> Unit = ::writeAtomically) {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { task ->
        Thread(task, THREAD_NAME).apply { isDaemon = true }
    }

    /** [text] is built on the writer thread. */
    fun submit(file: File, text: () -> String): CompletableFuture<Unit> =
        CompletableFuture.supplyAsync({ write(file, text()) }, executor)

    fun flush() {
        CompletableFuture.runAsync({}, executor).join()
    }

    companion object {
        const val THREAD_NAME = "scene-writer"

        /**
         * Writes a sibling temp file and moves it over [file], retrying while another process holds it, so a crash
         * never leaves half a scene. The temp file is deleted only once the last attempt failed, and that attempt's
         * error is thrown.
         */
        fun writeAtomically(file: File, text: String) =
            writeAtomically(file, text) { temp, target -> replaceWithRetry(temp, target) }

        internal fun writeAtomically(file: File, text: String, replace: (File, File) -> Unit) {
            val dir = file.absoluteFile.parentFile
            dir.mkdirs()
            val temp = File(dir, "${file.name}.tmp")
            temp.writeText(text)
            try {
                replace(temp, file)
            } finally {
                temp.delete()
            }
        }
    }
}
