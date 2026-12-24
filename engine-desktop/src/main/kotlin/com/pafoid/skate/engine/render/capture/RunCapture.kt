package com.pafoid.skate.engine.render.capture

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiDevice
import org.lwjgl.stb.STBImageWrite.stbi_write_jpg
import org.lwjgl.stb.STBImageWrite.stbi_write_png
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * In-app frame capture for the build queue's run lane: desktop captures of GLFW windows are black on the build
 * host, so the app reads its own back buffer. Configured by environment variables; off (no object, no per-frame cost)
 * when [ENV_DIR] is unset:
 * - [ENV_DIR]: the output directory.
 * - [ENV_SHOTS]: comma-separated seconds after the window shows; each writes `shot-<t>s.png` (t as given: `5`, `2.5`).
 * - [ENV_FPS]: frames per second (0 < fps <= [MAX_FPS]) written as `frames/frame-<ms>.jpg`, ms zero-padded so the
 *   names sort in time order.
 *
 * A shot not reached when the window closes is taken from the last frame (the one drawn after the close request),
 * so a shot at the end of a session is never lost to the close racing it.
 */
class RunCapture internal constructor(
    val config: Config,
    private val write: (File, Int, Int, ByteBuffer, Boolean) -> Unit,
    private val log: (String) -> Unit = { logger.logEngine("[run-capture] $it") },
    private val awaitWrites: () -> Unit = {},
) {
    data class Config(val dir: File, val shots: List<Double>, val fps: Double)

    private val pendingShots = ArrayDeque(config.shots.sorted())
    private val frameInterval = if (config.fps > 0) 1.0 / config.fps else Double.POSITIVE_INFINITY
    private var nextFrameAt = 0.0
    private val namedShots = ArrayDeque<String>()
    private var readback: ByteBuffer? = null
    private var broken = false

    /** Frame and shot counts written so far (tests, the log). */
    var shotsTaken = 0
        private set
    var framesTaken = 0
        private set

    fun shootNext(name: String) {
        namedShots += name
    }

    /**
     * Call once per frame after drawing and before present. [elapsed] is seconds since the window showed,
     * [width] x [height] the back buffer size, [closing] true on the last frame. Reads back only when a shot or a
     * video frame is due.
     */
    fun onFrame(device: RhiDevice, elapsed: Double, width: Int, height: Int, closing: Boolean) {
        if (broken || width <= 0 || height <= 0) return  // minimized: the shots wait for a visible frame
        val dueShots = takeDueShots(elapsed, closing)
        val frameDue = config.fps > 0 && elapsed >= nextFrameAt
        if (dueShots.isEmpty() && !frameDue) return
        val pixels = try {
            read(device, width, height)
        } catch (e: RuntimeException) {
            log("readback failed at ${"%.2f".format(Locale.ROOT, elapsed)} s, capture off: ${e.message}")
            broken = true
            return
        }
        for (name in dueShots) {
            val file = File(config.dir, "shot-$name.png")
            write(file, width, height, flipRows(pixels, width, height), false)
            shotsTaken++
            log("${file.name} at ${"%.2f".format(Locale.ROOT, elapsed)} s (${width}x$height)${if (closing) ", last frame" else ""}")
        }
        if (frameDue) {
            val ms = (elapsed * 1000).toLong()
            write(File(config.dir, "frames/frame-${"%07d".format(Locale.ROOT, ms)}.jpg"), width, height, flipRows(pixels, width, height), true)
            framesTaken++
            // Next slot on the fps grid, skipping slots a slow frame missed
            nextFrameAt = (Math.floor(elapsed / frameInterval) + 1) * frameInterval
        }
    }

    private fun takeDueShots(elapsed: Double, closing: Boolean): List<String> {
        val due = ArrayList<String>()
        while (pendingShots.isNotEmpty() && (closing || pendingShots.first() <= elapsed)) {
            due += "${label(pendingShots.removeFirst())}s"
        }
        due += namedShots
        namedShots.clear()
        return due
    }

    /** Waits until every image handed to the writer is on disk (tests; a normal exit waits in a shutdown hook). */
    fun flush() = awaitWrites()

    /** The back buffer as top-down RGBA8 rows (the RHI reads bottom-up, like GL). */
    private fun read(device: RhiDevice, width: Int, height: Int): ByteBuffer {
        val size = width * height * 4
        val buf = readback?.takeIf { it.capacity() == size }
            ?: ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder()).also { readback = it }
        buf.clear()
        device.readPixels(null, 0, IntRect(0, 0, width, height), PixelFormat.RGBA8, buf)
        return buf
    }

    companion object {
        const val ENV_DIR = "SKATE_RUN_CAPTURE_DIR"
        const val ENV_SHOTS = "SKATE_RUN_CAPTURE_SHOTS"
        const val ENV_FPS = "SKATE_RUN_CAPTURE_FPS"
        const val MAX_FPS = 30.0
        const val JPEG_QUALITY = 80
        private val logger = LoggerService()

        /** The capture [env] asks for, or null when [ENV_DIR] is unset or blank. Bad entries are logged and skipped. */
        fun parse(env: Map<String, String>, log: (String) -> Unit = { logger.logEngine("[run-capture] $it", LoggerService.LogLevel.WARN) }): Config? {
            val dir = env[ENV_DIR]?.trim().takeUnless { it.isNullOrEmpty() } ?: return null
            val shots = env[ENV_SHOTS].orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { raw ->
                raw.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
                    ?: null.also { log("$ENV_SHOTS: '$raw' is not a time in seconds >= 0, skipped") }
            }.distinct()
            val fpsRaw = env[ENV_FPS]?.trim().orEmpty()
            val fps = if (fpsRaw.isEmpty()) 0.0 else fpsRaw.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 && it <= MAX_FPS }
                ?: 0.0.also { log("$ENV_FPS: '$fpsRaw' is not between 0 and $MAX_FPS, no video frames") }
            return Config(File(dir), shots, fps)
        }

        /** The capture this process's environment asks for, writing on a background thread; null when off. */
        fun fromEnvironment(env: Map<String, String> = System.getenv()): RunCapture? {
            val config = parse(env) ?: return null
            File(config.dir, "frames").takeIf { config.fps > 0 }?.mkdirs() ?: config.dir.mkdirs()
            val writer = BackgroundWriter()
            logger.logEngine("[run-capture] writing to ${config.dir.absolutePath}: shots ${config.shots}, ${config.fps} fps")
            return RunCapture(config, writer::submit, awaitWrites = writer::await).also { running = it }
        }

        private var running: RunCapture? = null

        fun shoot(name: String): Boolean {
            val capture = running ?: return false
            capture.shootNext(name)
            return true
        }

        /** `5.0` -> `5`, `2.5` -> `2.5`: the label the build queue asked for (Python's `{t:g}`). */
        fun label(seconds: Double): String =
            if (seconds == Math.rint(seconds) && seconds < 1e15) seconds.toLong().toString()
            else seconds.toBigDecimal().stripTrailingZeros().toPlainString()

        /**
         * A top-down, opaque copy of [bottomUp] (RGBA8, [width] x [height]). Alpha is forced to 255: the back buffer's
         * alpha is whatever blending left (ImGui writes < 1), and a PNG viewer would show those pixels as see-through.
         */
        fun flipRows(bottomUp: ByteBuffer, width: Int, height: Int): ByteBuffer {
            val row = width * 4
            val out = ByteBuffer.allocateDirect(row * height).order(ByteOrder.nativeOrder())
            val src = bottomUp.duplicate()
            for (y in 0 until height) {
                src.limit((height - y) * row).position((height - 1 - y) * row)
                out.position(y * row)
                out.put(src)
            }
            for (i in 3 until row * height step 4) out.put(i, -1)
            return out.clear()
        }
    }

    /**
     * Encodes and writes on one daemon thread, finished by a shutdown hook. A shot is always written; a video frame is
     * dropped while [MAX_PENDING_FRAMES] frames already wait, so a slow disk costs frames, not frame time or memory.
     */
    private class BackgroundWriter {
        private val pendingFrames = AtomicInteger()
        private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "run-capture-writer").apply { isDaemon = true } }
            .also { pool -> Runtime.getRuntime().addShutdownHook(Thread { pool.shutdown(); pool.awaitTermination(10, TimeUnit.SECONDS) }) }

        fun submit(file: File, width: Int, height: Int, rgba: ByteBuffer, jpeg: Boolean) {
            if (jpeg && pendingFrames.incrementAndGet() > MAX_PENDING_FRAMES) {
                pendingFrames.decrementAndGet()
                return
            }
            executor.execute {
                val ok = runCatching {
                    if (jpeg) stbi_write_jpg(file.path, width, height, 4, rgba, JPEG_QUALITY)
                    else stbi_write_png(file.path, width, height, 4, rgba, width * 4)
                }.getOrDefault(false)
                if (jpeg) pendingFrames.decrementAndGet()
                if (!ok) logger.logEngine("[run-capture] could not write ${file.path}", LoggerService.LogLevel.ERROR)
            }
        }

        fun await() {
            executor.submit {}.get(30, TimeUnit.SECONDS)
        }

        companion object {
            const val MAX_PENDING_FRAMES = 8
        }
    }
}
