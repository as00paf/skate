package com.pafoid.skate.engine.assets.decode.desktop

import com.pafoid.skate.engine.assets.decode.AudioDecoder
import com.pafoid.skate.engine.assets.decode.DecodedAudio
import com.pafoid.skate.engine.audio.Mp3Decoder
import com.pafoid.skate.engine.audio.PcmDecoders
import com.pafoid.skate.engine.audio.PcmStreamDecoder
import com.pafoid.skate.engine.audio.WavDecoder
import com.pafoid.skate.engine.platform.memory.DirectBufferAllocator
import com.pafoid.skate.engine.platform.memory.NativeMemory
import org.lwjgl.stb.STBVorbis.stb_vorbis_decode_filename
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer

class DesktopAudioDecoder : AudioDecoder {
    override val extensions: Set<String> = setOf("wav", "ogg", "mp3")

    override fun decode(path: String): DecodedAudio = when (File(path).extension.lowercase()) {
        "wav" -> WavDecoder(path).use { it.readAll() }
        "ogg" -> ogg(path)
        "mp3" -> Mp3Decoder(path).use { DecodedAudio(bytes(ShortBuffer.wrap(it.readAll())), it.channels, 16, it.sampleRate) }
        else -> throw IOException("Unsupported format '${File(path).extension}' for '$path'")
    }

    override fun openStream(path: String, mono: Boolean): PcmStreamDecoder = PcmDecoders.open(path, mono)

    private fun ogg(path: String): DecodedAudio {
        val channels = DirectBufferAllocator.alloc(Int.SIZE_BYTES).asIntBuffer()
        val sampleRate = DirectBufferAllocator.alloc(Int.SIZE_BYTES).asIntBuffer()
        val samples = stb_vorbis_decode_filename(path, channels, sampleRate)
            ?: throw IOException("STB Vorbis failed to load OGG '$path'")
        try {
            return DecodedAudio(bytes(samples), channels.get(0), 16, sampleRate.get(0))
        } finally {
            NativeMemory.free(samples)
        }
    }

    private fun bytes(samples: ShortBuffer): ByteArray {
        val out = ByteArray(samples.remaining() * 2)
        ByteBuffer.wrap(out).order(ByteOrder.nativeOrder()).asShortBuffer().put(samples.duplicate())
        return out
    }
}
