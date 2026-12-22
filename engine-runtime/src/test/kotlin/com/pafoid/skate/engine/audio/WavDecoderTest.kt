package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.assets.decode.DecodedAudio
import com.pafoid.skate.engine.audio.replay.AudioReplayFrame
import com.pafoid.skate.engine.audio.replay.ReplayVoicePlayer
import com.pafoid.skate.engine.core.LoggerService
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val PCM = 1
private const val FLOAT = 3
private const val MU_LAW = 7

class WavDecoderTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun Wav_8BitSamples_StreamAs16Bit_AndLoadAs8Bit() {
        val file = wav(PCM, 1, 8000, 8, byteArrayOf(0, 127, 128.toByte(), -1))
        assertArrayEquals(shortArrayOf(-32768, -256, 0, 32512), stream(file))
        val whole = load(file)
        assertEquals(8, whole.bitsPerSample)
        assertArrayEquals(byteArrayOf(0, 127, 128.toByte(), -1), whole.pcm)
    }

    @Test
    fun Wav_16BitStereo_KeepsEverySample() {
        val file = wav(PCM, 2, 44100, 16, le16(1, -2, 300, -32768))
        assertBoth(shortArrayOf(1, -2, 300, -32768), file)
        val whole = load(file)
        assertEquals(2, whole.channels)
        assertEquals(44100, whole.sampleRate)
    }

    @Test
    fun Wav_24And32BitSamples_KeepTheirTop16Bits() {
        val s24 = byteArrayOf(0x11, 0x34, 0x12, 0, 0, 0x80.toByte())
        assertBoth(shortArrayOf(0x1234, -32768), wav(PCM, 1, 48000, 24, s24))
        val s32 = byteArrayOf(0x78, 0x56, 0x34, 0x12, -1, -1, -1, -1)
        assertBoth(shortArrayOf(0x1234, -1), wav(PCM, 2, 48000, 32, s32))
    }

    @Test
    fun Wav_FloatSamples_AreScaledAndClipped() {
        assertBoth(shortArrayOf(16383, -32767, 32767, 0), wav(FLOAT, 2, 48000, 32, le32f(0.5f, -1f, 2f, 0f)))
    }

    @Test
    fun Wav_Extensible_AndOddChunks_AreRead() {
        val extensible = ByteBuffer.allocate(40).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(0xFFFE.toShort()).putShort(1).putInt(22050).putInt(44100).putShort(2).putShort(16)
            .putShort(22).putShort(16).putInt(4).putShort(1).array()
        val file = file(riff(chunk("LIST", byteArrayOf(1, 2, 3)), chunk("fmt ", extensible), chunk("data", le16(7, 8))))
        assertBoth(shortArrayOf(7, 8), file)
        assertEquals(22050, load(file).sampleRate)
    }

    @Test
    fun Wav_UnsetDataSize_ReadsToTheEnd_AndAnIncompleteFrameIsDropped() {
        val file = wav(PCM, 2, 8000, 16, le16(5, 6, 7))
        file.writeBytes(file.readBytes().also { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(40, -1) })
        assertBoth(shortArrayOf(5, 6), file)
    }

    @Test
    fun Wav_Seconds_ComeFromTheHeader() {
        WavDecoder(wav(PCM, 2, 8000, 24, ByteArray(4000 * 6))).use { assertEquals(0.5, it.seconds) }
    }

    @Test
    fun Wav_Read_KeepsWholeFrames_AndRewinds() {
        WavDecoder(wav(PCM, 2, 8000, 16, le16(1, 2, 3, 4, 5, 6))).use {
            val out = ShortArray(5)
            assertEquals(4, it.read(out))
            assertEquals(2, it.read(out))
            assertEquals(5, out[0])
            assertEquals(0, it.read(out))
            it.rewind()
            assertEquals(4, it.read(out))
            assertEquals(1, out[0])
        }
    }

    @Test
    fun Wav_UnsupportedFiles_NameTheirFormat_AndAreNotKeptOpen() {
        assertRefused("format $MU_LAW", wav(MU_LAW, 1, 8000, 8, ByteArray(8)))
        assertRefused("64-bit float", wav(FLOAT, 1, 8000, 64, ByteArray(8)))
        assertRefused("6 channels", wav(PCM, 6, 8000, 16, ByteArray(12)))
        assertRefused("not a WAV", file("OggS....vorbis".toByteArray()))
        assertRefused("no data chunk", file(riff(chunk("fmt ", fmt(PCM, 1, 8000, 16)))))
        assertRefused("no fmt chunk", file(riff(chunk("data", ByteArray(4)))))
    }

    @Test
    fun PcmDecoders_OpenWav_DownmixesForPositionalVoices() {
        val file = wav(PCM, 2, 8000, 16, le16(100, 300, -10, -30))
        PcmDecoders.open(file.path, mono = true).use {
            val out = ShortArray(2)
            assertEquals(1, it.channels)
            assertEquals(2, it.read(out))
            assertArrayEquals(shortArrayOf(200, -20), out)
        }
    }

    @Test
    fun StreamingPlayer_StartsAWavMidway_AndRepeatsItsLoopRegion() {
        val sink = RecordingSink()
        val decoder = WavDecoder(wav(PCM, 1, 100, 16, le16(0, 1, 2, 3, 4, 5, 6, 7, 8, 9)))
        val region = LoopFrames(3, 7)
        val player = StreamingPlayer(decoder, sink, true, bufferCount = 2, chunkSamples = 4, loopRegion = region)
        player.start(5)
        repeat(4) { player.update() }
        player.close()
        assertEquals(listOf<Short>(5, 6, 3, 4, 5, 6, 3, 4, 5, 6), sink.played.take(10))
    }

    @Test
    fun ReplayVoicePlayer_NamesAnUnsupportedWavOnce() {
        val logger = mockk<LoggerService>(relaxed = true)
        val engine = AudioEngine(logger, FakeAudioBackend().backend).apply { init() }
        val player = ReplayVoicePlayer(engine, logger, PcmDecoders::open) { SoundImportSettings() }
        val frame = AudioReplayFrame(1)
        checkNotNull(frame.add()).apply {
            id = 1
            clip = wav(MU_LAW, 1, 8000, 8, ByteArray(8)).path
        }
        repeat(3) { player.sync(frame, restart = true) }
        assertEquals(0, player.activeCount)
        verify(exactly = 1) { logger.log(match { it.contains("format $MU_LAW") }, any(), any()) }
    }

    private class RecordingSink : StreamSink {
        val played = mutableListOf<Short>()
        private val queued = ArrayDeque<Int>()
        override fun createBuffers(count: Int) = IntArray(count) { it + 1 }
        override fun deleteBuffers(ids: IntArray) = Unit
        override fun upload(bufferId: Int, pcm: ShortArray, sampleCount: Int, channels: Int, sampleRate: Int) {
            for (i in 0 until sampleCount) played += pcm[i]
        }
        override fun queue(bufferId: Int) = queued.addLast(bufferId)
        override fun unqueueProcessed(): IntArray = queued.toIntArray().also { queued.clear() }
        override fun queuedCount() = queued.size
        override fun isStopped() = false
        override fun play() = Unit
    }

    private fun assertBoth(expected: ShortArray, file: File) {
        assertArrayEquals(expected, stream(file))
        val whole = load(file)
        assertEquals(16, whole.bitsPerSample)
        val loaded = ShortArray(whole.pcm.size / 2)
        ByteBuffer.wrap(whole.pcm).order(ByteOrder.nativeOrder()).asShortBuffer().get(loaded)
        assertArrayEquals(expected, loaded)
    }

    private fun assertRefused(reason: String, file: File) {
        val message = assertThrows<IOException> { WavDecoder(file) }.message.orEmpty()
        assertTrue(message.contains(reason), message)
        assertTrue(file.delete(), "$file is still open")
    }

    private fun stream(file: File): ShortArray = WavDecoder(file).use {
        val out = ShortArray(64)
        out.copyOf(it.read(out))
    }

    private fun load(file: File): DecodedAudio = WavDecoder(file).use { it.readAll() }

    private fun wav(format: Int, channels: Int, rate: Int, bits: Int, data: ByteArray): File =
        file(riff(chunk("fmt ", fmt(format, channels, rate, bits)), chunk("data", data)))

    private fun file(bytes: ByteArray): File = File.createTempFile("clip", ".wav", dir).apply { writeBytes(bytes) }

    private fun fmt(format: Int, channels: Int, rate: Int, bits: Int): ByteArray {
        val frame = channels * bits / 8
        return ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(format.toShort()).putShort(channels.toShort()).putInt(rate)
            .putInt(rate * frame).putShort(frame.toShort()).putShort(bits.toShort()).array()
    }

    private fun chunk(id: String, body: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        write(id.toByteArray())
        write(size(body.size))
        write(body)
        if (body.size % 2 == 1) write(0)
    }.toByteArray()

    private fun riff(vararg chunks: ByteArray): ByteArray {
        val body = chunks.fold("WAVE".toByteArray()) { all, chunk -> all + chunk }
        return "RIFF".toByteArray() + size(body.size) + body
    }

    private fun size(value: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()

    private fun le16(vararg values: Int): ByteArray =
        ByteBuffer.allocate(values.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            .apply { values.forEach { putShort(it.toShort()) } }.array()

    private fun le32f(vararg values: Float): ByteArray =
        ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            .apply { values.forEach { putFloat(it) } }.array()
}
