package com.pafoid.skate.android.video

import android.media.MediaCodec
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import com.pafoid.skate.engine.audio.WavDecoder
import com.pafoid.skate.engine.audio.replay.AudioTimeGrid
import com.pafoid.skate.engine.render.video.VideoSpec
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.ByteOrder

internal class AudioTrackEncoder(
    wavFile: File,
    spec: VideoSpec,
    private val gate: TrackGate<MediaFormat>,
    private val track: Int,
) : Closeable {
    private val wav = WavDecoder(wavFile)
    private val codec: MediaCodec
    private val grid = AudioTimeGrid(spec.fps, wav.sampleRate)
    private val frameBytes = wav.channels * Short.SIZE_BYTES
    private val info = MediaCodec.BufferInfo()
    private var clock = SoundClock(SoundClock.USUAL_DELAY_SAMPLES, wav.sampleRate)
    private var framesQueued = 0L

    init {
        var created: MediaCodec? = null
        var ready = false
        try {
            created = MediaCodec.createEncoderByType(MIME)
            val format = MediaFormat.createAudioFormat(MIME, wav.sampleRate, wav.channels).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, spec.audioBitsPerSecond)
            }
            created.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            created.start()
            codec = created
            ready = true
        } finally {
            if (!ready) {
                created?.release()
                wav.close()
            }
        }
    }

    fun encodeFrame(frame: Long) {
        val pcm = ShortArray(grid.samplesFor(frame) * wav.channels)
        val count = wav.read(pcm)
        var offset = 0
        while (offset < count) offset += queue(pcm, offset, count - offset)
        drain(0L)
    }

    fun finish() {
        val index = awaitInput()
        codec.queueInputBuffer(index, 0, 0, timeUs(), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        val deadline = System.nanoTime() + STALL_NANOS
        while (!drain(WAIT_US)) {
            if (System.nanoTime() > deadline) throw IOException("The sound encoder stopped responding")
        }
    }

    private fun queue(pcm: ShortArray, offset: Int, left: Int): Int {
        val index = awaitInput()
        val input = checkNotNull(codec.getInputBuffer(index)) { "no input buffer $index" }
        val frames = minOf(left / wav.channels, input.remaining() / frameBytes)
        input.order(ByteOrder.nativeOrder()).asShortBuffer().put(pcm, offset, frames * wav.channels)
        codec.queueInputBuffer(index, 0, frames * frameBytes, timeUs(), 0)
        framesQueued += frames
        return frames * wav.channels
    }

    private fun timeUs() = framesQueued * MICROS_PER_SECOND / wav.sampleRate

    private fun awaitInput(): Int {
        val deadline = System.nanoTime() + STALL_NANOS
        while (true) {
            val index = codec.dequeueInputBuffer(WAIT_US)
            if (index >= 0) return index
            drain(0L)
            if (System.nanoTime() > deadline) throw IOException("The sound encoder stopped responding")
        }
    }

    private fun drain(waitUs: Long): Boolean {
        while (true) {
            val index = codec.dequeueOutputBuffer(info, waitUs)
            when {
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> begin(codec.outputFormat)
                index >= 0 -> if (take(index)) return true
                else -> return false
            }
        }
    }

    private fun begin(format: MediaFormat) {
        val delay = format.getInteger(MediaFormat.KEY_ENCODER_DELAY, 0)
        if (delay > 0) clock = SoundClock(delay, wav.sampleRate)
        gate.format(track, format)
    }

    private fun take(index: Int): Boolean {
        try {
            codec.encodedSample(index, info)?.let { packet ->
                clock.videoTimeUs(info.presentationTimeUs)?.let { gate.sample(track, packet, it, keyFrame = true) }
            }
        } finally {
            codec.releaseOutputBuffer(index, false)
        }
        return info.isLast
    }

    override fun close() {
        try {
            codec.release()
        } finally {
            wav.close()
        }
    }

    companion object {
        const val MIME = MediaFormat.MIMETYPE_AUDIO_AAC
        private const val MICROS_PER_SECOND = 1_000_000L
        private const val WAIT_US = 10_000L
        private const val STALL_NANOS = 10_000_000_000L
    }
}
