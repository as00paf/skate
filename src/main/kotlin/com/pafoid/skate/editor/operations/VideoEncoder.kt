package com.pafoid.skate.editor.operations

import java.io.File
import java.util.concurrent.TimeUnit

interface VideoEncoder {
    fun unavailable(): String?

    fun encode(framesDir: File, pattern: String, fps: Int, video: File)
}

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

        fun commandLine(executable: String, input: File, fps: Int, video: File): List<String> = listOf(
            executable, "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
            "-framerate", fps.toString(), "-start_number", "0", "-i", input.path,
            "-c:v", "libx264", "-pix_fmt", "yuv420p", "-vf", "pad=ceil(iw/2)*2:ceil(ih/2)*2",
            "-r", fps.toString(), "-movflags", "+faststart", video.path,
        )

        fun findOnPath(path: String? = System.getenv("PATH"), windows: Boolean = isWindows()): File? {
            val names = if (windows) listOf("ffmpeg.exe", "ffmpeg.cmd", "ffmpeg.bat") else listOf("ffmpeg")
            return path.orEmpty().split(File.pathSeparatorChar).asSequence()
                .map { it.trim().removeSurrounding("\"") }
                .filter { it.isNotEmpty() }
                .flatMap { dir -> names.asSequence().map { File(dir, it) } }
                .firstOrNull { it.isFile && (windows || it.canExecute()) }
                ?.absoluteFile
        }

        fun tail(text: String, lines: Int = 5): String =
            text.lines().map { it.trim() }.filter { it.isNotEmpty() }.takeLast(lines).joinToString(" | ").ifEmpty { "no output" }

        private fun isWindows() = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)
    }
}
