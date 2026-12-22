package com.pafoid.skate.engine.audio.replay

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.io.path.createTempDirectory

class WavWriterTest {
    private val dir = createTempDirectory("wav").toFile()

    @AfterEach
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun read(file: File): ByteBuffer = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)

    private fun tag(b: ByteBuffer, at: Int) = String(ByteArray(4) { b.get(at + it) }, Charsets.US_ASCII)

    @Test
    fun pcm16_HeaderDescribesTheData() {
        val file = File(dir, "a.wav")
        WavWriter(file, 48_000).use { it.write(FloatArray(200) { 0.25f }, 100) }
        val b = read(file)
        assertEquals("RIFF", tag(b, 0))
        assertEquals(36 + 400, b.getInt(4))
        assertEquals("WAVE", tag(b, 8))
        assertEquals("fmt ", tag(b, 12))
        assertEquals(1, b.getShort(20).toInt())
        assertEquals(2, b.getShort(22).toInt())
        assertEquals(48_000, b.getInt(24))
        assertEquals(48_000 * 4, b.getInt(28))
        assertEquals(4, b.getShort(32).toInt())
        assertEquals(16, b.getShort(34).toInt())
        assertEquals("data", tag(b, 36))
        assertEquals(400, b.getInt(40))
        assertEquals(44L + 400, file.length())
        assertEquals((0.25f * Short.MAX_VALUE).toInt().toShort(), b.getShort(44))
    }

    @Test
    fun pcm16_ClipsOutOfRangeSamples() {
        assertEquals(Short.MAX_VALUE, WavWriter.toPcm16(2f))
        assertEquals((-Short.MAX_VALUE).toShort(), WavWriter.toPcm16(-2f))
        assertEquals(0.toShort(), WavWriter.toPcm16(Float.NaN))
    }

    @Test
    fun float32_KeepsTheMixAsRendered() {
        val file = File(dir, "f.wav")
        WavWriter(file, 44_100, format = WavFormat.FLOAT32).use { it.write(floatArrayOf(1.5f, -0.5f), 1) }
        val b = read(file)
        assertEquals(3, b.getShort(20).toInt())
        assertEquals(32, b.getShort(34).toInt())
        assertEquals(8, b.getInt(40))
        assertEquals(1.5f, b.getFloat(44))
        assertEquals(-0.5f, b.getFloat(48))
    }

    @Test
    fun manyWrites_CountFramesAndSeconds() {
        val file = File(dir, "n.wav")
        val writer = WavWriter(file, 48_000)
        val block = FloatArray(1600 * 2)
        repeat(30) { writer.write(block, 1600) }
        writer.close()
        writer.close()
        assertEquals(48_000L, writer.frames)
        assertEquals(1.0, writer.seconds, 1e-12)
        assertEquals(44L + 48_000 * 4, file.length())
    }
}
