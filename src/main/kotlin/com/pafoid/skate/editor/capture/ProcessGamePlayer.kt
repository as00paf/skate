package com.pafoid.skate.editor.capture

import com.pafoid.skate.editor.operations.GamePlayer
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.PlayEnd
import com.pafoid.skate.editor.operations.PlayRequest
import com.pafoid.skate.editor.operations.SheetCell
import com.pafoid.skate.engine.render.capture.CapturedFrame
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

/**
 * `project.play`'s [GamePlayer]: the game in a child process, its output in files, killed with every process it
 * started (a `.bat` or an exe launcher may start the JVM as a child) when its timeout passes. [pollMillis] is how
 * often it checks for the exit and the automation acknowledgement.
 */
class ProcessGamePlayer(private val pollMillis: Long = 100) : GamePlayer {
    override fun play(request: PlayRequest): PlayEnd {
        request.stdout.absoluteFile.parentFile?.mkdirs()
        request.stderr.absoluteFile.parentFile?.mkdirs()
        val builder = ProcessBuilder(request.launch.command)
            .directory(request.launch.workDir)
            .redirectOutput(request.stdout)
            .redirectError(request.stderr)
        builder.environment().putAll(request.environment)
        val start = System.nanoTime()
        val process = try {
            builder.start()
        } catch (e: IOException) {
            throw OpFailure("Could not start the game (${request.launch.command.joinToString(" ")}): ${e.message}")
        }
        // No input: a game that reads stdin gets end of file at once.
        runCatching { process.outputStream.close() }
        fun elapsed() = (System.nanoTime() - start) / 1e9
        while (true) {
            val acked = request.ackFile == null || request.ackFile.isFile
            val limit = if (acked) request.timeoutSeconds else minOf(request.noAckTimeoutSeconds, request.timeoutSeconds)
            val left = limit - elapsed()
            if (left <= 0) break
            if (process.waitFor(minOf(pollMillis, (left * 1000).toLong().coerceAtLeast(1)), TimeUnit.MILLISECONDS)) {
                return PlayEnd(process.exitValue(), timedOut = false, wallSeconds = elapsed())
            }
        }
        kill(process)
        return PlayEnd(null, timedOut = true, wallSeconds = elapsed())
    }

    /** The children first, so a launcher cannot respawn them; waits a little for the files to close. */
    private fun kill(process: Process) {
        val children = runCatching { process.descendants().toList() }.getOrDefault(emptyList())
        children.forEach { runCatching { it.destroyForcibly() } }
        process.destroyForcibly()
        runCatching { process.waitFor(KILL_WAIT_SECONDS, TimeUnit.SECONDS) }
        children.forEach { runCatching { it.onExit().get(KILL_WAIT_SECONDS, TimeUnit.SECONDS) } }
    }

    override fun writeSheet(cells: List<SheetCell>, out: File): Boolean {
        val frames = cells.mapNotNull { cell -> read(cell.file)?.let { CaptureImages.Cell(it, cell.label) } }
        if (frames.isEmpty()) return false
        CaptureImages.writeSheet(frames, out)
        return true
    }

    companion object {
        private const val KILL_WAIT_SECONDS = 5L

        /** A PNG or JPEG as an RGBA frame; null when it cannot be read. */
        fun read(file: File): CapturedFrame? {
            val image = runCatching { ImageIO.read(file) }.getOrNull() ?: return null
            val rgba = ByteArray(image.width * image.height * CapturedFrame.BYTES_PER_PIXEL)
            var i = 0
            for (y in 0 until image.height) for (x in 0 until image.width) {
                val argb = image.getRGB(x, y)
                rgba[i++] = (argb shr 16).toByte()
                rgba[i++] = (argb shr 8).toByte()
                rgba[i++] = argb.toByte()
                rgba[i++] = -1
            }
            return CapturedFrame(image.width, image.height, rgba)
        }
    }
}
