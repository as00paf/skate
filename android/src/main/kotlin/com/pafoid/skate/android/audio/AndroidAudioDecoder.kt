package com.pafoid.skate.android.audio

import com.pafoid.skate.engine.assets.decode.AudioDecoder
import com.pafoid.skate.engine.assets.decode.DecodedAudio
import com.pafoid.skate.engine.audio.MonoDownmix
import com.pafoid.skate.engine.audio.PcmStreamDecoder
import com.pafoid.skate.engine.audio.WavDecoder
import java.io.File
import java.io.IOException

class AndroidAudioDecoder : AudioDecoder {
    override val extensions: Set<String> = setOf("wav", "ogg", "mp3")

    override fun decode(path: String): DecodedAudio = when (val extension = File(path).extension.lowercase()) {
        "wav" -> WavDecoder(path).use { it.readAll() }
        in STREAMABLE -> MediaCodecPcmStream(path, mono = false).use { PcmStreams.readAll(it, path) }
        else -> throw IOException("Unsupported format '$extension' for '$path'")
    }

    override fun openStream(path: String, mono: Boolean): PcmStreamDecoder = when (File(path).extension.lowercase()) {
        "wav" -> openWav(path, mono)
        in STREAMABLE -> ReadAheadPcmStream(MediaCodecPcmStream(path, mono), name = File(path).name)
        else -> throw IOException("Cannot open '$path': only ${extensions.joinToString()} are supported")
    }

    private fun openWav(path: String, mono: Boolean): PcmStreamDecoder {
        val decoder = WavDecoder(path)
        return if (mono && decoder.channels > 1) MonoDownmix(decoder) else decoder
    }

    private companion object {
        val STREAMABLE = setOf("ogg", "mp3")
    }
}
