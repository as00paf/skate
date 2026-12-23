package com.pafoid.skate.engine.render.video

import com.pafoid.skate.engine.audio.replay.WavFormat
import com.pafoid.skate.engine.audio.replay.WavWriter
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

class MjpegAviEncoderTest {
    @TempDir
    lateinit var dir: File

    private val fakeJpeg = JpegEncoder { rgba, _, _, _ ->
        ByteArray(3 + (rgba.get(rgba.position()).toInt() and 0x7F)) { it.toByte() }
    }
    private val encoder = MjpegAviEncoder(fakeJpeg)

    private fun wav(frames: Int, rate: Int = 48_000, format: WavFormat = WavFormat.PCM16): File {
        val file = File(dir, "sound-$frames-$format.wav")
        WavWriter(file, rate, 2, format).use { it.write(FloatArray(frames * 2) { i -> (i % 100) / 100f }, frames) }
        return file
    }

    private fun encode(spec: VideoSpec, frames: Int): AviFile {
        encoder.open(spec)
        repeat(frames) { encoder.writeFrame(ByteBuffer.allocate(16).put(0, it.toByte())) }
        encoder.finish()
        return AviFile(spec.file)
    }

    @Test
    fun Avi_HoldsEveryFrameInOrder_WithAMatchingIndex() {
        val avi = encode(VideoSpec(2, 2, 25, File(dir, "silent.avi")), 7)
        assertEquals(listOf(2, 2, 25, 7), listOf(avi.width, avi.height, avi.fps, avi.frameCount))
        assertEquals((0 until 7).map { it + 3 }, avi.frames.map { it.size })
        assertTrue(avi.indexMatches)
        assertEquals(0, avi.audioRate, "no audio stream")
    }

    @Test
    fun Avi_IndexGrowsPastItsFirstAllocation() {
        val avi = encode(VideoSpec(2, 2, 60, File(dir, "long.avi")), 1100)
        assertEquals(1100, avi.frameCount)
        assertTrue(avi.indexMatches)
    }

    @Test
    fun Audio_IsInterleaved_AndCutAtTheVideosEnd() {
        val source = wav(48_000)
        val avi = encode(VideoSpec(2, 2, 30, File(dir, "sound.avi"), source), 7)
        assertEquals(48_000, avi.audioRate)
        assertEquals(7 * 1600, avi.audioSamples)
        val samples = source.readBytes().copyOfRange(WavWriter.HEADER_BYTES, WavWriter.HEADER_BYTES + 7 * 1600 * 4)
        assertArrayEquals(samples, avi.audio)
        assertEquals(List(7) { listOf("video", "audio") }.flatten(), avi.order)
        assertTrue(avi.indexMatches)
    }

    @Test
    fun Audio_ShorterThanTheVideo_EndsEarly() {
        val avi = encode(VideoSpec(2, 2, 30, File(dir, "short.avi"), wav(2000)), 5)
        assertEquals(2000, avi.audioSamples)
        assertEquals(5, avi.frameCount)
    }

    @Test
    fun Audio_InFloat_IsWrittenAs16Bit() {
        val avi = encode(VideoSpec(2, 2, 30, File(dir, "float.avi"), wav(1600, format = WavFormat.FLOAT32)), 1)
        val pcm16 = encode(VideoSpec(2, 2, 30, File(dir, "pcm.avi"), wav(1600)), 1)
        assertArrayEquals(pcm16.audio, avi.audio)
    }

    @Test
    fun Audio_ThatIsNotAWav_IsRefused_AndNothingIsLeftOpen() {
        val file = File(dir, "refused.avi")
        val stub = File(dir, "x.wav").also { it.writeText("RIFF") }
        assertThrows<IOException> { encoder.open(VideoSpec(2, 2, 30, file, stub)) }
        assertFalse(file.exists())
        assertEquals(1, encode(VideoSpec(2, 2, 30, file), 1).frameCount)
    }

    @Test
    fun Cancel_DeletesTheFile_AndTheEncoderCanStartAgain() {
        val spec = VideoSpec(2, 2, 30, File(dir, "cancelled.avi"))
        encoder.open(spec)
        encoder.writeFrame(ByteBuffer.allocate(16))
        encoder.cancel()
        assertFalse(spec.file.exists())
        encoder.cancel()
        assertEquals(2, encode(spec, 2).frameCount)
    }

    @Test
    fun VideoSpec_RefusesOddSizes() {
        assertThrows<IllegalArgumentException> { VideoSpec(1921, 1080, 30, File("a.avi")) }
        assertThrows<IllegalArgumentException> { VideoSpec(1920, 1080, 0, File("a.avi")) }
        val small = VideoSpec(1280, 720, 30, File("a.avi"), null, 6_000_000, 128_000)
        assertEquals(small, VideoPreset.SMALL.spec(File("a.avi")))
    }
}
