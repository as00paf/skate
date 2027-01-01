package com.pafoid.skate.engine.audio

import fr.delthas.javamp3.Sound
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/**
 * Streams an MP3 file as 16-bit PCM with JavaMP3 (fr.delthas:javamp3, MIT, pure Java). Only MPEG-1 Layer III
 * (32/44.1/48 kHz, what music is normally encoded as) is supported; MPEG-2/2.5 files fail with an [IOException].
 * ID3v2 tags (cover art included) are skipped. Decoder failures are reported as [IOException].
 */
class Mp3Decoder(private val file: File) : PcmStreamDecoder {
    private var sound: Sound = open()
    override val channels: Int = if (sound.isStereo) 2 else 1
    override val sampleRate: Int = sound.samplingFrequency
    private var bytes = ByteArray(0)

    constructor(path: String) : this(File(path))

    private fun open(): Sound {
        val input = BufferedInputStream(FileInputStream(file), 64 * 1024)
        return try {
            Sound(input)
        } catch (e: Exception) {
            input.close()
            throw IOException("Cannot decode MP3 '${file.path}' (only MPEG-1 Layer III is supported): ${e.message ?: e}", e)
        }
    }

    override fun read(out: ShortArray): Int {
        val frameBytes = channels * 2
        val wanted = (out.size * 2) - (out.size * 2) % frameBytes
        if (bytes.size < wanted) bytes = ByteArray(wanted)
        var filled = 0
        try {
            while (filled < wanted) {
                val n = sound.read(bytes, filled, wanted - filled)
                if (n <= 0) break
                filled += n
            }
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("Corrupt MP3 data in '${file.path}': ${e.message ?: e}", e)
        }
        val samples = (filled - filled % frameBytes) / 2
        for (i in 0 until samples) {
            out[i] = ((bytes[2 * i].toInt() and 0xFF) or (bytes[2 * i + 1].toInt() shl 8)).toShort()
        }
        return samples
    }

    override fun rewind() {
        sound.close()
        sound = open()
    }

    override fun close() = sound.close()

    /** Decodes the whole file (for short, non-streamed sounds). */
    fun readAll(): ShortArray {
        val result = ArrayList<ShortArray>()
        val chunk = ShortArray(16384)
        var total = 0
        while (true) {
            val n = read(chunk)
            if (n == 0) break
            result += chunk.copyOf(n)
            total += n
        }
        val pcm = ShortArray(total)
        var at = 0
        result.forEach { it.copyInto(pcm, at); at += it.size }
        return pcm
    }
}

/** Opens the incremental decoder for a sound file by its extension, case ignored. */
object PcmDecoders {
    val EXTENSIONS = setOf("wav", "ogg", "mp3")

    /** [mono] downmixes multichannel files: OpenAL only spatialises (pans) mono sources. */
    fun open(path: String, mono: Boolean = false): PcmStreamDecoder {
        val decoder = when (File(path).extension.lowercase()) {
            "wav" -> WavDecoder(path)
            "ogg" -> StbVorbisDecoder(path)
            "mp3" -> Mp3Decoder(path)
            else -> throw IOException("Cannot open '$path': only ${EXTENSIONS.joinToString()} are supported")
        }
        return if (mono && decoder.channels > 1) MonoDownmix(decoder) else decoder
    }
}

/** Averages the channels of [inner] into one, for positional (3D) sources. */
class MonoDownmix(private val inner: PcmStreamDecoder) : PcmStreamDecoder {
    override val channels = 1
    override val sampleRate get() = inner.sampleRate
    override fun seek(frame: Long) = inner.seek(frame)
    private var buffer = ShortArray(0)

    override fun read(out: ShortArray): Int {
        val n = inner.channels
        if (buffer.size != out.size * n) buffer = ShortArray(out.size * n)
        val frames = inner.read(buffer) / n
        for (f in 0 until frames) {
            var sum = 0
            for (c in 0 until n) sum += buffer[f * n + c]
            out[f] = (sum / n).toShort()
        }
        return frames
    }

    override fun rewind() = inner.rewind()
    override fun close() = inner.close()
}
