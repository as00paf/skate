package com.pafoid.skate.android.audio

import com.pafoid.skate.engine.assets.decode.DecodedAudio
import com.pafoid.skate.engine.audio.PcmStreamDecoder
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object PcmStreams {
    /** Reads [stream] to its end as 16-bit PCM in the platform's byte order. */
    fun readAll(stream: PcmStreamDecoder, path: String): DecodedAudio {
        if (stream.channels !in 1..2) throw IOException("'$path': ${stream.channels} channels; only 1 or 2 are supported")
        val chunk = ShortArray(CHUNK - CHUNK % stream.channels)
        val bytes = ByteBuffer.allocate(chunk.size * 2).order(ByteOrder.nativeOrder())
        val out = ByteArrayOutputStream()
        while (true) {
            val n = stream.read(chunk)
            if (n == 0) break
            bytes.clear()
            bytes.asShortBuffer().put(chunk, 0, n)
            out.write(bytes.array(), 0, n * 2)
        }
        return DecodedAudio(out.toByteArray(), stream.channels, 16, stream.sampleRate)
    }

    private const val CHUNK = 8192
}
