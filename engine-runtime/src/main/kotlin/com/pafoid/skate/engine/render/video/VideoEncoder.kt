package com.pafoid.skate.engine.render.video

import java.io.File
import java.nio.ByteBuffer
import java.util.ServiceLoader

/**
 * One video to encode: [width] x [height] pixels (both even, as 4:2:0 video needs) at a constant [fps], written to
 * [file]. [audio] is a finished 16-bit PCM WAV that starts with the first frame and lasts as long as the video; null
 * for a silent video. An encoder that takes no bit rate ignores [videoBitsPerSecond] and [audioBitsPerSecond].
 */
data class VideoSpec(
    val width: Int,
    val height: Int,
    val fps: Int,
    val file: File,
    val audio: File? = null,
    val videoBitsPerSecond: Int = VideoPreset.SHARE.videoBitsPerSecond,
    val audioBitsPerSecond: Int = VideoPreset.SHARE.audioBitsPerSecond,
) {
    init {
        require(width > 0 && height > 0 && width % 2 == 0 && height % 2 == 0) {
            "a video's width and height must be even, was $width x $height"
        }
        require(fps > 0) { "fps must be positive, was $fps" }
    }
}

/** The export qualities a player picks from. */
enum class VideoPreset(
    val width: Int,
    val height: Int,
    val fps: Int,
    val videoBitsPerSecond: Int,
    val audioBitsPerSecond: Int,
) {
    SHARE(1920, 1080, 30, 12_000_000, 192_000),
    SMOOTH(1920, 1080, 60, 20_000_000, 192_000),
    SMALL(1280, 720, 30, 6_000_000, 128_000);

    fun spec(file: File, audio: File? = null): VideoSpec =
        VideoSpec(width, height, fps, file, audio, videoBitsPerSecond, audioBitsPerSecond)

    /** Bytes [frames] frames and their sound take at this preset's bit rates. */
    fun bytesAtBitRate(frames: Int): Long =
        (videoBitsPerSecond.toLong() + audioBitsPerSecond) * frames / fps / Byte.SIZE_BITS
}

/** How an encoder takes its frames: the top row first, without padding. */
enum class VideoFrameFormat {
    /** 8 bits a channel, opaque, full-range sRGB. */
    RGBA {
        override fun bytes(width: Int, height: Int) = width * height * 4
    },

    /** Limited-range BT.709: a byte of luma for each pixel, then a Cb and Cr pair for each 2 x 2 pixels. */
    NV12 {
        override fun bytes(width: Int, height: Int) = width * height / 2 * 3
    };

    /** Bytes of one frame. */
    abstract fun bytes(width: Int, height: Int): Int
}

/**
 * Writes one video file: [open], [writeFrame] for each frame in order, then [finish] or [cancel]. All calls come from
 * one thread, not the main one, so they may block. A call that fails throws; [cancel] then cleans up.
 */
interface VideoEncoder {
    /** Extension of the files it writes, without the dot; the caller names [VideoSpec.file] with it. */
    val fileExtension: String

    /** What [writeFrame] takes; the same for every video. */
    val frameFormat: VideoFrameFormat get() = VideoFrameFormat.RGBA

    /** About how large a video of [frames] frames at [preset] gets, with its sound. */
    fun estimatedBytes(preset: VideoPreset, frames: Int): Long = preset.bytesAtBitRate(frames)

    fun open(spec: VideoSpec)

    /** The next frame, as [frameFormat] says, from [frame]'s position. */
    fun writeFrame(frame: ByteBuffer)

    /** Completes the file. When it throws, [cancel] still has to be called. */
    fun finish()

    /** Stops and deletes the unfinished file; does nothing when not open. */
    fun cancel()
}

/** The platform's video encoders. */
object VideoEncoders {
    /** Whether [create] gives an encoder. Unlike [create], quick enough for the main thread. */
    val isAvailable: Boolean get() = jpeg != null || create() != null

    /**
     * A new encoder for one video: the first registered [VideoEncoderProvider]'s that works on this machine, else
     * [MjpegAviEncoder]. With [extension], only one whose files have it. Null when there is none. The first call may
     * take seconds, while the machine's encoders are tried: make it off the main thread.
     */
    fun create(extension: String? = null): VideoEncoder? = select(extension, providers, jpeg)

    internal fun select(
        extension: String?,
        providers: List<VideoEncoderProvider>,
        jpeg: JpegEncoder?,
    ): VideoEncoder? {
        val motionJpeg = jpeg?.let(::MjpegAviEncoder)
        if (extension != null && extension == motionJpeg?.fileExtension) return motionJpeg
        val best = providers.firstNotNullOfOrNull(VideoEncoderProvider::create) ?: motionJpeg
        return best?.takeIf { extension == null || it.fileExtension == extension }
    }

    private val providers: List<VideoEncoderProvider> by lazy {
        ServiceLoader.load(VideoEncoderProvider::class.java, VideoEncoders::class.java.classLoader).toList()
    }

    private val jpeg: JpegEncoder? by lazy {
        ServiceLoader.load(JpegEncoder::class.java, VideoEncoders::class.java.classLoader).firstOrNull()
    }
}

/** A platform's own video encoder, registered as a `java.util.ServiceLoader` service. */
fun interface VideoEncoderProvider {
    /** A new encoder for one video, or null when this machine cannot run it. Must be safe to call from any thread. */
    fun create(): VideoEncoder?
}

/** The platform's JPEG compressor, registered as a `java.util.ServiceLoader` service. */
fun interface JpegEncoder {
    /**
     * [rgba] (RGBA8 from its position, top row first, alpha ignored) as a JPEG file's bytes; [quality] is 1 to 100.
     * Throws [java.io.IOException] when it fails.
     */
    fun encode(rgba: ByteBuffer, width: Int, height: Int, quality: Int): ByteArray
}
