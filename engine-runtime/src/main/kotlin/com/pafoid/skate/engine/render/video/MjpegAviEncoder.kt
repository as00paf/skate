package com.pafoid.skate.engine.render.video

import com.pafoid.skate.engine.audio.WavDecoder
import com.pafoid.skate.engine.audio.replay.AudioTimeGrid
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Motion JPEG video with 16-bit PCM audio in an AVI file: no codec library or licence, but large files (about
 * 550 MB a minute at 1080p30). Every frame is a key frame. [VideoSpec.audio] is interleaved with the frames and cut at
 * the video's end. Files stop at 2 GB, where AVI readers become unreliable: [writeFrame] then throws.
 */
class MjpegAviEncoder(private val jpeg: JpegEncoder, private val quality: Int = DEFAULT_QUALITY) : VideoEncoder {
    private class Session(val spec: VideoSpec, val avi: AviWriter, val wav: WavDecoder?) {
        val grid = wav?.let { AudioTimeGrid(spec.fps, it.sampleRate) }
        var frames = 0L
    }

    private var session: Session? = null

    override val fileExtension: String get() = "avi"

    override fun estimatedBytes(preset: VideoPreset, frames: Int): Long {
        val picture = frames * (preset.width.toDouble() * preset.height * BYTES_PER_PIXEL)
        return (picture + frames.toDouble() / preset.fps * PCM_BYTES_PER_SECOND).toLong()
    }

    override fun open(spec: VideoSpec) {
        check(session == null) { "The encoder is already writing ${session?.spec?.file}" }
        val wav = spec.audio?.let { WavDecoder(it) }
        val avi = try {
            AviWriter(spec.file, spec.width, spec.height, spec.fps, wav?.sampleRate ?: 0, wav?.channels ?: 0)
        } catch (e: IOException) {
            wav?.close()
            throw e
        }
        session = Session(spec, avi, wav)
    }

    override fun writeFrame(frame: ByteBuffer) {
        val s = checkNotNull(session) { "The encoder is not open" }
        s.avi.writeVideo(jpeg.encode(frame, s.spec.width, s.spec.height, quality))
        val samples = s.grid?.samplesFor(s.frames) ?: 0
        s.frames++
        s.wav?.let { wav -> writeAudio(s.avi, wav, samples) }
    }

    private fun writeAudio(avi: AviWriter, wav: WavDecoder, frames: Int) {
        val pcm = ShortArray(frames * wav.channels)
        val count = wav.read(pcm)
        if (count == 0) return
        val bytes = ByteBuffer.allocate(count * Short.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        bytes.asShortBuffer().put(pcm, 0, count)
        avi.writeAudio(bytes.array())
    }

    override fun finish() {
        val s = checkNotNull(session) { "The encoder is not open" }
        s.wav?.close()
        s.avi.close()
        session = null
    }

    override fun cancel() {
        val s = session ?: return
        session = null
        s.wav?.close()
        s.avi.abandon()
        s.spec.file.delete()
    }

    companion object {
        const val DEFAULT_QUALITY = 90

        /** Measured on 1080p30 gameplay at [DEFAULT_QUALITY]. */
        private const val BYTES_PER_PIXEL = 0.145
        private const val PCM_BYTES_PER_SECOND = 48_000 * 2 * 2
    }
}
