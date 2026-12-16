package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.capture.CaptureImages
import com.pafoid.skate.engine.render.capture.CapturedFrame
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/** `scene.record`'s mp4 encoder: ffmpeg found on the PATH, its command line, and its absence. */
class FfmpegEncoderTest {
    @Test
    fun FindOnPath_TakesTheFirstFolderThatHasFfmpeg() {
        val dir = createTempDirectory("skate-ffmpeg-path").toFile()
        try {
            val empty = File(dir, "empty").apply { mkdirs() }
            val win = File(dir, "win").apply { mkdirs() }
            File(win, "ffmpeg.exe").writeText("")
            val unix = File(dir, "unix").apply { mkdirs() }
            File(unix, "ffmpeg").apply { writeText("") }.setExecutable(true)
            val path = listOf(empty, win, unix).joinToString(File.pathSeparator) { it.path }

            assertEquals(File(win, "ffmpeg.exe").absoluteFile, FfmpegEncoder.findOnPath(path, windows = true))
            assertEquals(File(win, "ffmpeg.exe").absoluteFile, FfmpegEncoder.findOnPath("\"${win.path}\"", windows = true), "quoted PATH entries")
            assertNull(FfmpegEncoder.findOnPath(empty.path, windows = true))
            assertNull(FfmpegEncoder.findOnPath(null, windows = true))
            assertNull(FfmpegEncoder.findOnPath(File.pathSeparator, windows = false))
            assertNull(FfmpegEncoder.findOnPath(win.path, windows = false), "ffmpeg.exe is not a Unix executable name")
            assertEquals(File(unix, "ffmpeg").absoluteFile, FfmpegEncoder.findOnPath(listOf(empty, unix).joinToString(File.pathSeparator) { it.path }, windows = false))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun NoFfmpeg_IsUnavailable_AndEncodeSaysWhy() {
        val encoder = FfmpegEncoder(locate = { null })
        val reason = encoder.unavailable()!!
        assertTrue("mp4 needs ffmpeg on the PATH" in reason, reason)
        val e = assertThrows(OpFailure::class.java) { encoder.encode(File("."), CaptureRequest.SEQUENCE_PATTERN, 30, File("video.mp4")) }
        assertEquals(FfmpegEncoder.NO_FFMPEG, e.message)
        assertNull(FfmpegEncoder(locate = { File("ffmpeg") }).unavailable())
    }

    @Test
    fun CommandLine_ReadsTheNumberedSequenceAtFps_AndWritesAnEvenSizedH264() {
        val args = FfmpegEncoder.commandLine("ffmpeg", File("frames", "frame-%05d.png"), 24, File("out.mp4"))
        assertEquals("ffmpeg", args.first())
        assertEquals("out.mp4", args.last())
        fun after(flag: String) = args[args.indexOf(flag) + 1]
        assertEquals("24", after("-framerate"))
        assertEquals("0", after("-start_number"))
        assertEquals(File("frames", "frame-%05d.png").path, after("-i"))
        assertEquals("libx264", after("-c:v"))
        assertEquals("yuv420p", after("-pix_fmt"))
        assertTrue("pad=" in after("-vf"))
        assertTrue("-nostdin" in args && "-y" in args, "never waits on a prompt")
    }

    @Test
    fun Tail_KeepsTheLastLines() {
        assertEquals("c | d", FfmpegEncoder.tail("a\nb\n\nc\r\nd\n", lines = 2))
        assertEquals("no output", FfmpegEncoder.tail(""))
    }

    /** Runs only where ffmpeg is on the PATH: three odd-sized frames become an mp4. */
    @Test
    fun Encode_WithFfmpegOnThePath_WritesTheMp4() {
        val exe = FfmpegEncoder.findOnPath()
        assumeTrue(exe != null, "ffmpeg is not on the PATH")
        val dir = createTempDirectory("skate-ffmpeg-encode").toFile()
        try {
            val frames = File(dir, "frames")
            repeat(3) { i ->
                val frame = CapturedFrame(17, 9, ByteArray(17 * 9 * 4) { (i * 80).toByte() })
                CaptureImages.writePng(frame, File(frames, CaptureRequest.SEQUENCE_PATTERN.format(i)))
            }
            val video = File(dir, "video.mp4")
            FfmpegEncoder().encode(frames, CaptureRequest.SEQUENCE_PATTERN, 30, video)
            assertTrue(video.length() > 0, "mp4 written")

            val e = assertThrows(OpFailure::class.java) { FfmpegEncoder().encode(File(dir, "none"), CaptureRequest.SEQUENCE_PATTERN, 30, File(dir, "bad.mp4")) }
            assertTrue(e.message!!.startsWith("ffmpeg failed"), e.message)
        } finally {
            dir.deleteRecursively()
        }
    }
}
