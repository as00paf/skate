package com.pafoid.skate.engine.render.video

import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** A running FFmpeg that reads its frames from standard input. */
internal class FfmpegProcess(command: List<String>) {
    private val process = ProcessBuilder(command).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
    private val chunk = ByteArray(CHUNK_BYTES)
    private val messages = ArrayDeque<String>()
    private val reader = thread(isDaemon = true, name = "ffmpeg-messages") {
        try {
            process.errorStream.bufferedReader().forEachLine(::keep)
        } catch (_: IOException) {
            keep("its messages could not be read")
        }
    }

    private fun keep(line: String) = synchronized(messages) {
        if (messages.size == MESSAGES) messages.removeFirst()
        messages += line.trim()
    }

    fun write(data: ByteBuffer) {
        val source = data.duplicate()
        try {
            while (source.hasRemaining()) {
                val count = minOf(source.remaining(), chunk.size)
                source.get(chunk, 0, count)
                process.outputStream.write(chunk, 0, count)
            }
        } catch (e: IOException) {
            throw failure(e)
        }
    }

    /** Ends the input and waits for the file to be complete. */
    fun finish(timeoutSeconds: Long) {
        try {
            process.outputStream.close()
        } catch (e: IOException) {
            throw failure(e)
        }
        val problem = when {
            !process.waitFor(timeoutSeconds, TimeUnit.SECONDS) -> {
                kill()
                IOException("FFmpeg did not finish within $timeoutSeconds s")
            }
            process.exitValue() != 0 -> failure(null)
            else -> return
        }
        throw problem
    }

    /** Returns once the process is gone and has let go of its files. */
    fun kill() {
        process.destroyForcibly().waitFor()
    }

    private fun failure(cause: IOException?): IOException {
        if (!process.waitFor(EXIT_SECONDS, TimeUnit.SECONDS)) {
            kill()
            return IOException("FFmpeg stopped reading its input", cause)
        }
        reader.join(MILLIS_FOR_MESSAGES)
        val said = synchronized(messages) { messages.joinToString(" | ") }.ifEmpty { "no message" }
        return IOException("FFmpeg failed with exit code ${process.exitValue()}: $said", cause)
    }

    private companion object {
        const val CHUNK_BYTES = 1 shl 20
        const val MESSAGES = 8
        const val EXIT_SECONDS = 5L
        const val MILLIS_FOR_MESSAGES = 1000L
    }
}
