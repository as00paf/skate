package com.pafoid.skate.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.audio.AndroidAudioDecoder
import com.pafoid.skate.engine.assets.decode.PlatformDecoders
import com.pafoid.skate.engine.audio.PcmStreamDecoder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * `audio/noise-22050-stereo.ogg` is written by android/tools/make_vorbis_fixture.py: 2 channels at 22050 Hz, 22050
 * frames of noise; its last page ends 94 frames into the last packet, so the decoder must trim. stb_vorbis on the
 * desktop (LWJGL 3.3.6) decodes it to 2 channels, 22050 Hz, 22050 frames, peak 3048 (measured 2026-12-13).
 */
@RunWith(AndroidJUnit4::class)
class AndroidAudioDecoderTest {
    private val decoder = AndroidAudioDecoder()

    @Test
    fun decode_ogg_hasTheFixturesRateChannelsAndLength() {
        val audio = decoder.decode(ogg.path)
        assertEquals(2, audio.channels)
        assertEquals(16, audio.bitsPerSample)
        assertEquals(RATE, audio.sampleRate)
        assertEquals("frames", FRAMES, audio.pcm.size / 4)
        assertEquals(1f, audio.durationInSeconds, 1e-6f)
        val shorts = ByteBuffer.wrap(audio.pcm).order(ByteOrder.nativeOrder()).asShortBuffer()
        val peak = (0 until shorts.limit()).maxOf { Math.abs(shorts.get(it).toInt()) }
        // The platform's Vorbis decoder is fixed-point: close to stb_vorbis, not bit-identical
        assertTrue("peak $peak, stb_vorbis gives $STB_PEAK", Math.abs(peak - STB_PEAK) <= STB_PEAK / 10)
    }

    @Test
    fun openStream_ogg_readsTheSameSamplesAsDecode_andAgainAfterRewind() {
        val whole = decoder.decode(ogg.path).pcm
        decoder.openStream(ogg.path).use { stream ->
            assertEquals(2, stream.channels)
            assertEquals(RATE, stream.sampleRate)
            val first = readAll(stream)
            assertArrayEquals(whole, first)
            stream.rewind()
            assertArrayEquals("after rewind", first, readAll(stream))
        }
    }

    @Test
    fun openStream_mono_downmixesToOneChannel() {
        decoder.openStream(ogg.path, mono = true).use { stream ->
            assertEquals(1, stream.channels)
            assertEquals(FRAMES * 2, readAll(stream).size)
        }
    }

    @Test
    fun decode_missingFile_isAnIOException() {
        assertThrows(IOException::class.java) { decoder.decode(File(ogg.parentFile, "absent.ogg").path) }
        assertThrows(IOException::class.java) { decoder.openStream(File(ogg.parentFile, "music.wav").path) }
    }

    @Test
    fun platformDecoders_findTheAndroidDecoder() {
        assertTrue(PlatformDecoders.audio.javaClass.name, PlatformDecoders.audio is AndroidAudioDecoder)
    }

    /** 16-bit samples as bytes, read in uneven chunks. */
    private fun readAll(stream: PcmStreamDecoder): ByteArray {
        val chunk = ShortArray(1000 - 1000 % stream.channels)
        val out = ByteBuffer.allocate(FRAMES * 4 + chunk.size * 2).order(ByteOrder.nativeOrder())
        while (true) {
            val n = stream.read(chunk)
            if (n == 0) break
            out.asShortBuffer().put(chunk, 0, n)
            out.position(out.position() + n * 2)
        }
        return out.array().copyOf(out.position())
    }

    companion object {
        const val RATE = 22050
        const val FRAMES = 22050
        const val STB_PEAK = 3048
        lateinit var ogg: File

        @BeforeClass
        @JvmStatic
        fun copyFixture() {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            ogg = File(instrumentation.targetContext.cacheDir, "audio/noise-22050-stereo.ogg").apply { parentFile!!.mkdirs() }
            instrumentation.context.assets.open("audio/noise-22050-stereo.ogg").use { input -> ogg.outputStream().use { input.copyTo(it) } }
        }
    }
}
