package com.pafoid.skate.engine.render.video

import com.pafoid.skate.engine.utils.FfmpegBundle
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Encodes with the first [FfmpegProfile] that writes a test video on this machine, tried once per run of the game. An
 * encoder FFmpeg lists may still not open (no such hardware, no driver), so only a real encode counts.
 */
class FfmpegEncoderProvider internal constructor(
    private val platform: String?,
    private val program: (platform: String) -> File?,
    private val encodes: (command: List<String>, output: File) -> Boolean,
) : VideoEncoderProvider {
    constructor() : this(FfmpegBundle.hostPlatform(), { FfmpegBundle.program(it) }, ::encodesTestVideo)

    private class Working(val program: String, val profile: FfmpegProfile)

    private val working: Working? by lazy(::probe)

    override fun create(): VideoEncoder? = working?.let { FfmpegProcessEncoder(listOf(it.program), it.profile) }

    private fun probe(): Working? {
        val path = platform?.let(program)?.absolutePath ?: return null
        return try {
            FfmpegProfile.candidates(platform).firstOrNull { works(path, it) }?.let { Working(path, it) }
        } catch (_: IOException) {
            null
        }
    }

    private fun works(path: String, profile: FfmpegProfile): Boolean {
        val output = File.createTempFile("skate-encoder-test", ".${profile.container}")
        try {
            return encodes(listOf(path) + profile.probeArguments(output), output)
        } finally {
            output.delete()
        }
    }
}

private const val PROBE_SECONDS = 20L

/** Throws [IOException] when the program cannot start at all. */
private fun encodesTestVideo(command: List<String>, output: File): Boolean {
    val process = ProcessBuilder(command)
        .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()
    if (!process.waitFor(PROBE_SECONDS, TimeUnit.SECONDS)) {
        process.destroyForcibly().waitFor()
        return false
    }
    return process.exitValue() == 0 && output.length() > 0
}
