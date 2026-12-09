package com.pafoid.skate.engine.assets.decode

import com.pafoid.skate.engine.audio.PcmStreamDecoder
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/** An [ImageDecoder] that "decodes" any input to a [width] x [height] image filled with [fill], and counts frees. */
class FakeImageDecoder(private val width: Int = 2, private val height: Int = 3, private val fill: Byte = 7) : ImageDecoder {
    val decoded = ArrayList<Pair<String, Int>>()
    val freed = ArrayList<ByteBuffer>()
    var fails = false

    private fun image(source: String, channels: Int): DecodedImage? {
        if (fails) return null
        val n = if (channels == 0) 3 else channels
        decoded += source to channels
        val pixels = ByteBuffer.allocateDirect(width * height * n)
        while (pixels.hasRemaining()) pixels.put(fill)
        return DecodedImage(width, height, n, pixels.flip())
    }

    override fun decode(encoded: ByteBuffer, flip: Boolean, channels: Int) = image("memory:${encoded.remaining()}", channels)
    override fun decodeFile(path: String, flip: Boolean, channels: Int) = image(File(path).name, channels)
    override fun failureReason(): String = "fake failure"
    override fun free(pixels: ByteBuffer) { freed += pixels }
}

/** An [AudioDecoder] for "fake" files: one second of 8-bit mono silence at 8 kHz. */
class FakeAudioDecoder : AudioDecoder {
    val decoded = ArrayList<String>()
    override val extensions = setOf("fake")

    override fun decode(path: String): DecodedAudio {
        decoded += path
        return DecodedAudio(ByteArray(8000) { -128 }, 1, 8, 8000)
    }

    override fun openStream(path: String, mono: Boolean): PcmStreamDecoder = throw IOException("no streams")
}
