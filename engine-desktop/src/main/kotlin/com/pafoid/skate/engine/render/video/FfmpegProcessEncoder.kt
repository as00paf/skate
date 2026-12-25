package com.pafoid.skate.engine.render.video

import java.nio.ByteBuffer

/**
 * Encodes with the FFmpeg program that ships beside the game, as a separate process, so a crash in an encoder or a
 * driver fails the export and not the game. [FfmpegEncoderProvider] creates it with what works on this machine.
 */
class FfmpegProcessEncoder internal constructor(
    private val program: List<String>,
    private val profile: FfmpegProfile,
    private val finishSeconds: Long = FINISH_SECONDS,
) : VideoEncoder {
    private class Session(val spec: VideoSpec, val process: FfmpegProcess)

    private var session: Session? = null

    override val fileExtension: String get() = profile.container

    override val frameFormat: VideoFrameFormat get() = VideoFrameFormat.NV12

    override fun open(spec: VideoSpec) {
        check(session == null) { "The encoder is already writing ${session?.spec?.file}" }
        session = Session(spec, FfmpegProcess(program + profile.encodeArguments(spec)))
    }

    override fun writeFrame(frame: ByteBuffer) = current().process.write(frame)

    override fun finish() {
        current().process.finish(finishSeconds)
        session = null
    }

    override fun cancel() {
        val s = session ?: return
        session = null
        s.process.kill()
        s.spec.file.delete()
    }

    private fun current() = checkNotNull(session) { "The encoder is not open" }

    private companion object {
        const val FINISH_SECONDS = 300L
    }
}
