package com.pafoid.skate.android.audio

import com.pafoid.skate.engine.assets.decode.DecodedAudio
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Integer PCM WAV files (format 1, or WAVE_FORMAT_EXTENSIBLE with the PCM sub-format) of 1 or 2 channels. 8 and 16 bits
 * are kept; 24 and 32 bits keep their top 16 bits, as DesktopAudioDecoder does. Float WAV is refused.
 */
internal object WavReader {
    private const val PCM = 1
    private const val EXTENSIBLE = 0xFFFE

    fun decode(file: ByteArray, path: String): DecodedAudio {
        val bytes = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN)
        if (file.size < 12 || tag(bytes, 0) != "RIFF" || tag(bytes, 8) != "WAVE") throw IOException("'$path' is not a WAV file")
        var position = 12
        var format = -1
        var channels = 0
        var sampleRate = 0
        var bits = 0
        while (position + 8 <= file.size) {
            val id = tag(bytes, position)
            val size = bytes.getInt(position + 4).toLong() and 0xFFFFFFFFL
            val body = position + 8
            // A streamed WAV may leave the data size unset (0xFFFFFFFF), and a cut file ends early: read to the end
            val length = if (body + size > file.size) file.size - body else size.toInt()
            when (id) {
                "fmt " -> {
                    if (length < 16) throw IOException("'$path': fmt chunk of $length bytes")
                    format = bytes.getShort(body).toInt() and 0xFFFF
                    channels = bytes.getShort(body + 2).toInt()
                    sampleRate = bytes.getInt(body + 4)
                    bits = bytes.getShort(body + 14).toInt()
                    if (format == EXTENSIBLE && length >= 26) format = bytes.getShort(body + 24).toInt() and 0xFFFF
                }
                "data" -> {
                    if (format != PCM) throw IOException("'$path': WAV format $format is not integer PCM")
                    if (channels !in 1..2) throw IOException("'$path': $channels channels; only 1 or 2 are supported")
                    if (bits !in setOf(8, 16, 24, 32)) throw IOException("'$path': $bits-bit samples are not supported")
                    return DecodedAudio(pcm(file, body, length, bits), channels, minOf(bits, 16), sampleRate)
                }
            }
            position = body + length + (length and 1)
        }
        throw IOException("'$path': no ${if (format < 0) "fmt" else "data"} chunk")
    }

    private fun pcm(file: ByteArray, from: Int, length: Int, bits: Int): ByteArray {
        if (bits == 8) return file.copyOfRange(from, from + length)
        val bytesPerSample = bits / 8
        val count = length / bytesPerSample
        val out = ByteBuffer.allocate(count * 2).order(ByteOrder.nativeOrder())
        for (i in 0 until count) {
            // Little-endian: the top 16 bits are the sample's last two bytes
            val at = from + i * bytesPerSample + bytesPerSample - 2
            out.putShort(((file[at + 1].toInt() shl 8) or (file[at].toInt() and 0xFF)).toShort())
        }
        return out.array()
    }

    private fun tag(bytes: ByteBuffer, at: Int): String = String(CharArray(4) { (bytes.get(at + it).toInt() and 0xFF).toChar() })
}
