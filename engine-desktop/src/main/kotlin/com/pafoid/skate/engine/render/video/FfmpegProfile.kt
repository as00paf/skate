package com.pafoid.skate.engine.render.video

import java.io.File

/** One way to encode with FFmpeg: a [video] and an [audio] encoder, and the [container] both go in. */
internal data class FfmpegProfile(
    val container: String,
    val video: List<String>,
    val audio: List<String>,
    val pixels: String = "format=nv12",
    val device: List<String> = emptyList(),
) {
    /** Encodes raw [VideoFrameFormat.NV12] frames from standard input into [VideoSpec.file]. */
    fun encodeArguments(spec: VideoSpec): List<String> = buildList {
        addAll(QUIET)
        addAll(device)
        addAll(BT709_LIMITED)
        addAll(listOf("-f", "rawvideo", "-pixel_format", "nv12", "-video_size", "${spec.width}x${spec.height}"))
        addAll(listOf("-framerate", "${spec.fps}", "-i", "pipe:0"))
        spec.audio?.let { addAll(listOf("-f", "wav", "-i", it.absolutePath)) }
        addAll(videoArguments(spec.videoBitsPerSecond, spec.fps))
        if (spec.audio != null) addAll(audioArguments(spec.audioBitsPerSecond))
        addAll(outputArguments(spec.file))
    }

    /** Encodes a few black frames and silence into [file]. */
    fun probeArguments(file: File): List<String> = buildList {
        val preset = VideoPreset.SMALL
        addAll(QUIET)
        addAll(device)
        addAll(listOf("-f", "lavfi", "-i", "color=c=black:s=${preset.width}x${preset.height}:r=${preset.fps}:d=0.1"))
        addAll(listOf("-f", "lavfi", "-i", "anullsrc=r=48000:cl=stereo:d=0.1"))
        addAll(videoArguments(preset.videoBitsPerSecond, preset.fps))
        addAll(audioArguments(preset.audioBitsPerSecond))
        addAll(outputArguments(file))
    }

    private fun videoArguments(bitsPerSecond: Int, fps: Int): List<String> = buildList {
        addAll(listOf("-vf", pixels))
        addAll(video)
        addAll(listOf("-b:v", "$bitsPerSecond"))
        addAll(listOf("-maxrate", "${bitsPerSecond / 2 * 3}", "-bufsize", "${bitsPerSecond * 2}"))
        addAll(listOf("-g", "${fps * SECONDS_PER_KEY_FRAME}"))
    }

    private fun audioArguments(bitsPerSecond: Int) = audio + listOf("-b:a", "$bitsPerSecond")

    private fun outputArguments(file: File): List<String> {
        val playsWhileLoading = if (container == MP4) listOf("-movflags", "+faststart") else emptyList()
        return playsWhileLoading + listOf("-f", container, file.absolutePath)
    }

    companion object {
        const val MP4 = "mp4"
        const val WEBM = "webm"
        private const val SECONDS_PER_KEY_FRAME = 2
        private val QUIET = listOf("-hide_banner", "-nostdin", "-nostats", "-loglevel", "error", "-y")

        /** What the frames hold, which the encoders write into the file. */
        private val BT709_LIMITED = listOf(
            "-color_range", "tv", "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
        )

        private val VP9 = FfmpegProfile(
            WEBM,
            listOf("-c:v", "libvpx-vp9", "-deadline", "realtime", "-cpu-used", "6", "-row-mt", "1"),
            listOf("-c:a", "libopus"),
            pixels = "format=yuv420p",
        )

        /** What to try on [platform] (an FFmpeg build's folder name), best first: the system's H.264, then VP9. */
        fun candidates(platform: String): List<FfmpegProfile> = when (platform) {
            "win64" -> listOf("1", "0").map { hardware ->
                FfmpegProfile(
                    MP4,
                    listOf("-c:v", "h264_mf", "-hw_encoding", hardware, "-rate_control", "pc_vbr"),
                    listOf("-c:a", "aac_mf"),
                )
            }
            "macos" -> listOf("0", "1").map { software ->
                FfmpegProfile(
                    MP4,
                    listOf("-c:v", "h264_videotoolbox", "-allow_sw", software),
                    listOf("-c:a", "aac_at"),
                )
            }
            "linux64" -> listOf(
                FfmpegProfile(
                    MP4,
                    listOf("-c:v", "h264_vaapi"),
                    listOf("-c:a", "aac"),
                    pixels = "format=nv12,hwupload",
                    device = listOf("-vaapi_device", "/dev/dri/renderD128"),
                ),
            )
            else -> emptyList()
        } + VP9
    }
}
