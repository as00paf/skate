package com.pafoid.skate.android.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavReaderTest {
    @Test
    fun decode_keeps8BitUnsignedMono() {
        val audio = WavReader.decode(wav(format = 1, channels = 1, rate = 8000, bits = 8, data = byteArrayOf(0, 127, -1)), "a.wav")
        assertEquals(1, audio.channels)
        assertEquals(8, audio.bitsPerSample)
        assertEquals(8000, audio.sampleRate)
        assertArrayEquals(byteArrayOf(0, 127, -1), audio.pcm)
    }

    @Test
    fun decode_keeps16BitStereo_inThePlatformsByteOrder() {
        val audio = WavReader.decode(wav(1, 2, 44100, 16, le16(1, -2, 300, -32768)), "a.wav")
        assertEquals(2, audio.channels)
        assertEquals(16, audio.bitsPerSample)
        assertArrayEquals(shortArrayOf(1, -2, 300, -32768), shorts(audio.pcm))
    }

    @Test
    fun decode_keepsTheTop16Bits_of24And32BitSamples() {
        val s24 = byteArrayOf(0x11, 0x34, 0x12, 0x00, 0x00, 0x80.toByte()) // 0x123411, -0x800000
        assertArrayEquals(shortArrayOf(0x1234, -32768), shorts(WavReader.decode(wav(1, 1, 48000, 24, s24), "a.wav").pcm))
        val s32 = byteArrayOf(0x78, 0x56, 0x34, 0x12, -1, -1, -1, -1) // 0x12345678, -1
        val audio = WavReader.decode(wav(1, 2, 48000, 32, s32), "a.wav")
        assertEquals(16, audio.bitsPerSample)
        assertArrayEquals(shortArrayOf(0x1234, -1), shorts(audio.pcm))
    }

    @Test
    fun decode_readsExtensiblePcm_andSkipsOtherChunks_withTheirPadding() {
        val extensible = ByteBuffer.allocate(40).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(0xFFFE.toShort()).putShort(1).putInt(22050).putInt(44100).putShort(2).putShort(16)
            .putShort(22).putShort(16).putInt(4).putShort(1).array() // sub-format GUID starts with 1: PCM
        val file = riff(chunk("LIST", byteArrayOf(1, 2, 3)), chunk("fmt ", extensible), chunk("data", le16(7, 8)))
        val audio = WavReader.decode(file, "a.wav")
        assertEquals(22050, audio.sampleRate)
        assertArrayEquals(shortArrayOf(7, 8), shorts(audio.pcm))
    }

    @Test
    fun decode_readsToTheEnd_whenTheDataSizeIsUnsetOrTooLarge() {
        val file = wav(1, 1, 8000, 16, le16(5, 6, 7))
        ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN).putInt(40, -1)
        assertArrayEquals(shortArrayOf(5, 6, 7), shorts(WavReader.decode(file, "a.wav").pcm))
    }

    @Test
    fun decode_refusesFloatAndMoreThanTwoChannels() {
        val float = assertThrows(IOException::class.java) { WavReader.decode(wav(3, 1, 8000, 32, ByteArray(8)), "f.wav") }
        assertTrue(float.message, float.message.orEmpty().contains("not integer PCM"))
        val surround = assertThrows(IOException::class.java) { WavReader.decode(wav(1, 6, 8000, 16, ByteArray(12)), "s.wav") }
        assertTrue(surround.message, surround.message.orEmpty().contains("6 channels"))
    }

    @Test
    fun decode_refusesFilesThatAreNotWav() {
        assertThrows(IOException::class.java) { WavReader.decode("OggS....vorbis".toByteArray(), "x.wav") }
        assertThrows(IOException::class.java) { WavReader.decode(riff(chunk("fmt ", fmt(1, 1, 8000, 16))), "x.wav") }
    }

    private fun wav(format: Int, channels: Int, rate: Int, bits: Int, data: ByteArray) =
        riff(chunk("fmt ", fmt(format, channels, rate, bits)), chunk("data", data))

    private fun fmt(format: Int, channels: Int, rate: Int, bits: Int): ByteArray = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        .putShort(format.toShort()).putShort(channels.toShort()).putInt(rate)
        .putInt(rate * channels * bits / 8).putShort((channels * bits / 8).toShort()).putShort(bits.toShort()).array()

    private fun chunk(id: String, body: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(id.toByteArray())
        out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(body.size).array())
        out.write(body)
        if (body.size % 2 == 1) out.write(0)
        return out.toByteArray()
    }

    private fun riff(vararg chunks: ByteArray): ByteArray {
        val body = ByteArrayOutputStream().apply { write("WAVE".toByteArray()); chunks.forEach { write(it) } }.toByteArray()
        return "RIFF".toByteArray() + ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(body.size).array() + body
    }

    private fun le16(vararg values: Int): ByteArray =
        ByteBuffer.allocate(values.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply { values.forEach { putShort(it.toShort()) } }.array()

    private fun shorts(pcm: ByteArray): ShortArray {
        val buffer = ByteBuffer.wrap(pcm).order(ByteOrder.nativeOrder()).asShortBuffer()
        return ShortArray(buffer.remaining()).also { buffer.get(it) }
    }
}
