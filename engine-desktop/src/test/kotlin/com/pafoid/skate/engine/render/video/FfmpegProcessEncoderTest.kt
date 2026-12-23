package com.pafoid.skate.engine.render.video

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.system.exitProcess

class FfmpegProcessEncoderTest {
    @TempDir
    lateinit var dir: File

    private fun encoder(finishSeconds: Long = 60): FfmpegProcessEncoder {
        val java = File(System.getProperty("java.home"), "bin/java").path
        val program = listOf(java, "-cp", System.getProperty("java.class.path"), FakeFfmpeg::class.java.name)
        return FfmpegProcessEncoder(program, FfmpegProfile.candidates("win64").first(), finishSeconds)
    }

    private fun spec(name: String) = VideoSpec(W, H, 30, File(dir, name))

    private fun frame(value: Int): ByteBuffer {
        val direct = ByteBuffer.allocateDirect(W * H * 4)
        while (direct.hasRemaining()) direct.put(value.toByte())
        return direct.flip()
    }

    @Test
    fun Frames_ReachTheProgramWhole_AndFinishWaitsForTheFile() {
        val encoder = encoder()
        val spec = spec("été 1.mp4.part")
        encoder.open(spec)
        val first = frame(7)
        encoder.writeFrame(first)
        assertEquals(W * H * 4, first.remaining(), "the caller's position is untouched")
        encoder.writeFrame(frame(9))
        encoder.finish()
        val expected = ByteArray(W * H * 4) { 7 } + ByteArray(W * H * 4) { 9 }
        assertArrayEquals(expected, spec.file.readBytes())
        encoder.cancel()
        assertTrue(spec.file.exists(), "a finished video stays")
    }

    @Test
    fun ProgramThatFails_ReportsItsExitCodeAndMessage_AndCancelDeletesTheFile() {
        val encoder = encoder()
        val spec = spec("fail-at-start.mp4")
        encoder.open(spec)
        val error = assertThrows<IOException> {
            repeat(200) { encoder.writeFrame(frame(1)) }
            encoder.finish()
        }
        assertEquals("FFmpeg failed with exit code 3: no such encoder", error.message)
        encoder.cancel()
        assertFalse(spec.file.exists())
    }

    @Test
    fun ProgramThatFailsAtTheEnd_FailsTheFinish() {
        val encoder = encoder()
        val spec = spec("fail-at-end.mp4")
        encoder.open(spec)
        encoder.writeFrame(frame(1))
        val error = assertThrows<IOException> { encoder.finish() }
        assertTrue("disk full" in error.message.orEmpty(), error.message)
        encoder.cancel()
        assertFalse(spec.file.exists())
    }

    @Test
    fun ProgramThatNeverEnds_IsStoppedByTheTimeout() {
        val encoder = encoder(finishSeconds = 1)
        val spec = spec("hang.mp4")
        encoder.open(spec)
        encoder.writeFrame(frame(1))
        val error = assertThrows<IOException> { encoder.finish() }
        assertTrue("did not finish" in error.message.orEmpty(), error.message)
        encoder.cancel()
        assertFalse(spec.file.exists())
    }

    @Test
    fun Cancel_StopsTheProgramAndDeletesItsFile_AndTheEncoderCanBeUsedAgain() {
        val encoder = encoder()
        val spec = spec("cancelled.mp4")
        encoder.open(spec)
        encoder.writeFrame(frame(1))
        encoder.cancel()
        assertFalse(spec.file.exists())
        encoder.cancel()
        encoder.open(spec)
        encoder.finish()
        assertTrue(spec.file.exists())
    }

    @Test
    fun MissingProgram_FailsToOpen() {
        val encoder = FfmpegProcessEncoder(listOf(File(dir, "none").path), FfmpegProfile.candidates("win64").first())
        assertThrows<IOException> { encoder.open(spec("x.mp4")) }
        encoder.cancel()
    }

    private companion object {
        const val W = 640
        const val H = 480
    }
}

internal object FakeFfmpeg {
    @JvmStatic
    fun main(args: Array<String>) {
        val file = File(args.last())
        file.outputStream().use { out ->
            if ("fail-at-start" in file.name) fail(3, "no such encoder")
            System.`in`.copyTo(out)
        }
        if ("fail-at-end" in file.name) fail(1, "disk full")
        if ("hang" in file.name) Thread.sleep(600_000)
    }

    private fun fail(code: Int, message: String): Nothing {
        System.err.println(message)
        exitProcess(code)
    }
}
