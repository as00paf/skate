package com.pafoid.skate.engine.render.video

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class FfmpegProfileTest {
    private val video = File("Clips été/take.mp4.part")
    private val wav = File("take.wav")

    private fun List<String>.valueOf(flag: String): String = this[indexOf(flag) + 1]

    @Test
    fun Encode_ReadsRawFramesAndTheWav_AndNamesTheContainer() {
        val args = FfmpegProfile.candidates("win64").first().encodeArguments(VideoPreset.SHARE.spec(video, wav))
        assertEquals("nv12", args.valueOf("-pixel_format"))
        assertEquals("1920x1080", args.valueOf("-video_size"))
        assertEquals("30", args.valueOf("-framerate"))
        assertEquals(
            listOf("pipe:0", wav.absolutePath),
            args.indices.filter { args[it] == "-i" }.map { args[it + 1] },
        )
        assertEquals("h264_mf", args.valueOf("-c:v"))
        assertEquals("aac_mf", args.valueOf("-c:a"))
        val rates = listOf("-b:v", "-maxrate", "-bufsize").map { args.valueOf(it) }
        assertEquals(listOf("12000000", "18000000", "24000000"), rates)
        assertEquals("192000", args.valueOf("-b:a"))
        assertEquals("60", args.valueOf("-g"))
        assertEquals("+faststart", args.valueOf("-movflags"))
        val output = listOf("-f", "mp4", video.absolutePath)
        assertEquals(output, args.takeLast(3), "a .part file has no extension to go by")
        assertTrue("-nostdin" in args && "-y" in args)
    }

    @Test
    fun Encode_WithoutSound_HasOneInputAndNoAudioEncoder() {
        val args = FfmpegProfile.candidates("win64").first().encodeArguments(VideoPreset.SMALL.spec(video))
        assertEquals(1, args.count { it == "-i" })
        assertFalse("-c:a" in args || "-b:a" in args)
    }

    @Test
    fun Frames_AreDeclaredAsLimitedBt709_BeforeTheirInput() {
        for (platform in listOf("win64", "linux64", "macos")) {
            for (profile in FfmpegProfile.candidates(platform)) {
                val args = profile.encodeArguments(VideoPreset.SHARE.spec(video))
                val input = args.take(args.indexOf("-i"))
                assertEquals("tv", input.valueOf("-color_range"))
                for (flag in listOf("-colorspace", "-color_primaries", "-color_trc")) {
                    assertEquals("bt709", input.valueOf(flag))
                }
            }
        }
    }

    @Test
    fun Candidates_AreTheSystemsH264_HardwareFirst_ThenVp9() {
        fun encoders(platform: String) = FfmpegProfile.candidates(platform).map { it.video[1] }
        assertEquals(listOf("h264_mf", "h264_mf", "libvpx-vp9"), encoders("win64"))
        val hardware = FfmpegProfile.candidates("win64").take(2).map { it.video.valueOf("-hw_encoding") }
        assertEquals(listOf("1", "0"), hardware)
        assertEquals(listOf("h264_videotoolbox", "h264_videotoolbox", "libvpx-vp9"), encoders("macos"))
        assertEquals(listOf("0", "1"), FfmpegProfile.candidates("macos").take(2).map { it.video.valueOf("-allow_sw") })
        assertEquals(listOf("h264_vaapi", "libvpx-vp9"), encoders("linux64"))
        assertEquals("webm", FfmpegProfile.candidates("linux64").last().container)
    }

    @Test
    fun Vaapi_OpensItsDeviceBeforeTheInputs_AndUploadsTheFrames() {
        val args = FfmpegProfile.candidates("linux64").first().encodeArguments(VideoPreset.SHARE.spec(video))
        assertTrue(args.indexOf("-vaapi_device") in 0 until args.indexOf("-i"))
        assertTrue(args.valueOf("-vf").endsWith("format=nv12,hwupload"))
    }

    @Test
    fun Webm_HasOpusAndNoMp4Flags() {
        val args = FfmpegProfile.candidates("linux64").last().encodeArguments(VideoPreset.SHARE.spec(video, wav))
        assertEquals("libopus", args.valueOf("-c:a"))
        assertEquals("webm", args[args.size - 2])
        assertFalse("-movflags" in args)
    }

    @Test
    fun Probe_EncodesAGeneratedPictureAndSilence_WithTheSameEncoders() {
        val profile = FfmpegProfile.candidates("win64").first()
        val args = profile.probeArguments(video)
        assertTrue(args.any { it.startsWith("color=c=black:s=1280x720") } && args.any { it.startsWith("anullsrc") })
        assertFalse("pipe:0" in args)
        assertEquals("h264_mf", args.valueOf("-c:v"))
        assertEquals("aac_mf", args.valueOf("-c:a"))
        assertEquals("1", args.valueOf("-hw_encoding"))
    }
}
