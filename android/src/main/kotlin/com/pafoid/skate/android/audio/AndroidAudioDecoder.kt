package com.pafoid.skate.android.audio

import com.pafoid.skate.engine.assets.decode.AudioDecoder
import com.pafoid.skate.engine.assets.decode.DecodedAudio
import com.pafoid.skate.engine.audio.PcmStreamDecoder
import java.io.File
import java.io.IOException

/**
 * Android's AudioDecoder: Ogg Vorbis and MP3 through the platform's MediaExtractor and MediaCodec, so no Java Vorbis
 * port; WAV read directly. Registered in META-INF/services.
 */
class AndroidAudioDecoder : AudioDecoder {
    override val extensions: Set<String> = setOf("wav", "ogg", "mp3")

    override fun decode(path: String): DecodedAudio = when (val extension = File(path).extension.lowercase()) {
        "wav" -> WavReader.decode(File(path).readBytes(), path)
        in STREAMABLE -> MediaCodecPcmStream(path, mono = false).use { PcmStreams.readAll(it, path) }
        else -> throw IOException("Unsupported format '$extension' for '$path'")
    }

    override fun openStream(path: String, mono: Boolean): PcmStreamDecoder {
        if (File(path).extension.lowercase() !in STREAMABLE) {
            throw IOException("Cannot stream '$path': only ${STREAMABLE.joinToString()} are streamable")
        }
        return ReadAheadPcmStream(MediaCodecPcmStream(path, mono), name = File(path).name)
    }

    private companion object {
        val STREAMABLE = setOf("ogg", "mp3")
    }
}
