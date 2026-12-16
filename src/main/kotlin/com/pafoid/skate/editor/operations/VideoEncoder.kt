package com.pafoid.skate.editor.operations

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Turns a numbered PNG sequence into a video for `scene.record` (docs/design/CLI-5.md, Question A: ffmpeg from the
 * PATH, no bundled encoder). [FfmpegEncoder] is the session's; tests pass a fake.
 */
interface VideoEncoder {
    /** Null when [encode] can run; else why there is no video, as the result says it. */
    fun unavailable(): String?

    /**
     * Encodes `framesDir/<[pattern]>` (printf-numbered from 0) at [fps] frames per second into [video]. Throws
     * [OpFailure] with the encoder's own message when it fails.
     */
    fun encode(framesDir: File, pattern: String, fps: Int, video: File)
}

/**
 * H.264 mp4 through the `ffmpeg` executable that [locate] finds (by default on the PATH, looked up at each call, so a
 * long-lived MCP server sees an ffmpeg installed after it started). An odd frame size is padded by one pixel (yuv420p
 * needs even sizes); `+faststart` lets a browser play the file while it loads.
 */
class FfmpegEncoder(
    private val timeoutMinutes: Long = 30,
    private val locate: () -> File? = { findOnPath() },
) : VideoEncoder {
    override fun unavailable(): String? = if (locate() == null) NO_FFMPEG else null

    override fun encode(framesDir: File, pattern: String, fps: Int, video: File) {
        val exe = locate() ?: throw OpFailure(NO_FFMPEG)
        video.absoluteFile.parentFile?.mkdirs()
        val log = File.createTempFile("skate-ffmpeg", ".log")
        try {
            val process = ProcessBuilder(commandLine(exe.path, File(framesDir, pattern), fps, video))
                .redirectErrorStream(true)
                .redirectOutput(log)
                .start()
            if (!process.waitFor(timeoutMinutes, TimeUnit.MINUTES)) {
                process.destroyForcibly()
                throw OpFailure("ffmpeg did not finish in $timeoutMinutes minutes")
            }
            val exit = process.exitValue()
            if (exit != 0 || !video.isFile) {
                throw OpFailure("ffmpeg failed (exit $exit): ${tail(log.readText())}")
            }
        } finally {
            log.delete()
        }
    }

    companion object {
        const val NO_FFMPEG = "mp4 needs ffmpeg on the PATH (https://ffmpeg.org/download.html)"

        /** The ffmpeg arguments: the input sequence at [fps], H.264 yuv420p, even size, overwriting [video]. */
        fun commandLine(executable: String, input: File, fps: Int, video: File): List<String> = listOf(
            executable, "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
            "-framerate", fps.toString(), "-start_number", "0", "-i", input.path,
            "-c:v", "libx264", "-pix_fmt", "yuv420p", "-vf", "pad=ceil(iw/2)*2:ceil(ih/2)*2",
            "-r", fps.toString(), "-movflags", "+faststart", video.path,
        )

        /** `ffmpeg` (`ffmpeg.exe`, `.cmd`, `.bat` on Windows) in the first folder of [path] that has it; null when none does. */
        fun findOnPath(path: String? = System.getenv("PATH"), windows: Boolean = isWindows()): File? {
            val names = if (windows) listOf("ffmpeg.exe", "ffmpeg.cmd", "ffmpeg.bat") else listOf("ffmpeg")
            return path.orEmpty().split(File.pathSeparatorChar).asSequence()
                .map { it.trim().removeSurrounding("\"") }
                .filter { it.isNotEmpty() }
                .flatMap { dir -> names.asSequence().map { File(dir, it) } }
                .firstOrNull { it.isFile && (windows || it.canExecute()) }
                ?.absoluteFile
        }

        /** The last lines of ffmpeg's output, enough to say why it failed. */
        fun tail(text: String, lines: Int = 5): String =
            text.lines().map { it.trim() }.filter { it.isNotEmpty() }.takeLast(lines).joinToString(" | ").ifEmpty { "no output" }

        private fun isWindows() = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)
    }
}
