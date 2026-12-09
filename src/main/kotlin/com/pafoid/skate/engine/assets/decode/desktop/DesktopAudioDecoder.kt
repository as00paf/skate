package com.pafoid.skate.engine.assets.decode.desktop

import com.pafoid.skate.engine.assets.decode.AudioDecoder
import com.pafoid.skate.engine.assets.decode.DecodedAudio
import com.pafoid.skate.engine.audio.Mp3Decoder
import com.pafoid.skate.engine.audio.PcmDecoders
import com.pafoid.skate.engine.audio.PcmStreamDecoder
import com.pafoid.skate.engine.platform.memory.DirectBufferAllocator
import com.pafoid.skate.engine.platform.memory.NativeMemory
import org.lwjgl.stb.STBVorbis.stb_vorbis_decode_filename
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem

/** Desktop [AudioDecoder]: `javax.sound` for WAV (24/32-bit converted to 16-bit), stb_vorbis for Ogg, JavaMP3. */
class DesktopAudioDecoder : AudioDecoder {
    override val extensions: Set<String> = setOf("wav", "ogg", "mp3")

    override fun decode(path: String): DecodedAudio = when (File(path).extension.lowercase()) {
        "wav" -> wav(File(path))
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

    private fun wav(file: File): DecodedAudio {
        var format: AudioFormat
        var bytes: ByteArray
        AudioSystem.getAudioInputStream(file).use { stream ->
            format = stream.format
            bytes = stream.readAllBytes()
        }
        if (format.sampleSizeInBits > 16) {
            bytes = convertTo16Bit(bytes, format)
            format = AudioFormat(
                AudioFormat.Encoding.PCM_SIGNED, format.sampleRate, 16, format.channels,
                format.channels * 2, format.sampleRate, format.isBigEndian,
            )
        }
        if (format.channels !in 1..2 || format.sampleSizeInBits !in setOf(8, 16)) {
            throw IOException("SoundBuffer: Unsupported WAV format after conversion: ${format.channels} channels, ${format.sampleSizeInBits} bits")
        }
        return DecodedAudio(bytes, format.channels, format.sampleSizeInBits, format.sampleRate.toInt())
    }

    /** 24-bit or 32-bit little-endian samples to 16-bit. */
    private fun convertTo16Bit(bytes: ByteArray, format: AudioFormat): ByteArray {
        val bytesPerSample = format.sampleSizeInBits / 8
        val result = ByteArrayOutputStream(bytes.size / bytesPerSample * 2)
        for (i in bytes.indices step bytesPerSample * format.channels) {
            for (ch in 0 until format.channels) {
                val offset = i + ch * bytesPerSample
                if (offset + bytesPerSample <= bytes.size) {
                    var sample = 0
                    for (b in 0 until bytesPerSample) sample = sample or ((bytes[offset + b].toInt() and 0xFF) shl (b * 8))
                    if (sample and (1 shl (bytesPerSample * 8 - 1)) != 0) sample -= (1 shl (bytesPerSample * 8))
                    val sample16 = (sample shr (bytesPerSample * 8 - 16)).toShort()
                    result.write(sample16.toInt() and 0xFF)
                    result.write((sample16.toInt() shr 8) and 0xFF)
                }
            }
        }
        return result.toByteArray()
    }
}
