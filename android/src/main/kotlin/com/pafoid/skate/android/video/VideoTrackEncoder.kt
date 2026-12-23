package com.pafoid.skate.android.video

import android.media.MediaCodec
import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import android.os.Handler
import android.os.HandlerThread
import com.pafoid.skate.engine.render.video.VideoSpec
import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

internal class VideoTrackEncoder(
    private val spec: VideoSpec,
    private val gate: TrackGate<MediaFormat>,
    private val track: Int,
) : Closeable {
    private val thread = HandlerThread("video-output").apply { start() }
    private val ended = CountDownLatch(1)

    @Volatile
    private var failure: Exception? = null
    private val codec: MediaCodec
    private val window: EncoderWindow

    init {
        var created: MediaCodec? = null
        var ready = false
        try {
            created = MediaCodec.createEncoderByType(MIME)
            created.setCallback(Output(), Handler(thread.looper))
            val (format, size) = format(created.codecInfo.getCapabilitiesForType(MIME))
            created.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val frame = PixelSize(spec.width, spec.height)
            window = EncoderWindow(created.createInputSurface(), frame, size, created::start)
            codec = created
            ready = true
        } finally {
            if (!ready) {
                awaitOutput()
                created?.release()
            }
        }
    }

    private fun format(capabilities: CodecCapabilities): Pair<MediaFormat, PixelSize> {
        val video = checkNotNull(capabilities.videoCapabilities) { "$MIME has no video capabilities" }
        val alignment = PixelSize(video.widthAlignment, video.heightAlignment)
        val frame = PixelSize(spec.width, spec.height)
        val size = fitVideo(frame, alignment) { video.isSizeSupported(it.width, it.height) }
        val format = MediaFormat.createVideoFormat(MIME, size.width, size.height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, video.bitrateRange.clamp(spec.videoBitsPerSecond))
            setInteger(MediaFormat.KEY_FRAME_RATE, spec.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, KEY_FRAME_SECONDS)
            setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            setInteger(MediaFormat.KEY_PRIORITY, OFFLINE)
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
            setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            if (capabilities.profileLevels.any { it.profile == CodecProfileLevel.AVCProfileHigh }) {
                setInteger(MediaFormat.KEY_PROFILE, CodecProfileLevel.AVCProfileHigh)
            }
        }
        return format to size
    }

    fun encodeFrame(frame: Long, rgba: ByteBuffer) {
        throwFailure()
        window.draw(rgba, frame * NANOS_PER_SECOND / spec.fps)
        throwFailure()
    }

    fun finish() {
        codec.signalEndOfInputStream()
        val done = ended.await(STALL_SECONDS, TimeUnit.SECONDS)
        throwFailure()
        if (!done) throw IOException("The video encoder stopped responding")
    }

    private fun throwFailure() {
        failure?.let { throw IOException("The video encoder stopped: ${it.message}", it) }
    }

    override fun close() {
        try {
            window.close()
        } finally {
            awaitOutput()
            codec.release()
        }
    }

    private fun awaitOutput() {
        thread.quit()
        thread.join()
    }

    private inner class Output : MediaCodec.Callback() {
        override fun onInputBufferAvailable(codec: MediaCodec, index: Int) = Unit

        override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) = guarded {
            gate.format(track, format)
        }

        override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) = guarded {
            try {
                if (failure == null) take(codec, index, info)
            } finally {
                codec.releaseOutputBuffer(index, false)
            }
            if (info.isLast) ended.countDown()
        }

        private fun take(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
            val data = codec.encodedSample(index, info) ?: return
            val key = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
            gate.sample(track, data, info.presentationTimeUs, key)
        }

        override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) = fail(e)

        @Suppress("TooGenericExceptionCaught")
        private inline fun guarded(work: () -> Unit) {
            try {
                work()
            } catch (e: Exception) {
                fail(e)
            }
        }

        private fun fail(e: Exception) {
            if (failure == null) failure = e
            ended.countDown()
        }
    }

    companion object {
        const val MIME = MediaFormat.MIMETYPE_VIDEO_AVC
        private const val KEY_FRAME_SECONDS = 1
        private const val OFFLINE = 1
        private const val NANOS_PER_SECOND = 1_000_000_000L
        private const val STALL_SECONDS = 10L
    }
}
