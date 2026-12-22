package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.engine.audio.PcmDecoders
import com.pafoid.skate.engine.audio.PcmStreamDecoder
import com.pafoid.skate.engine.audio.WavDecoder
import java.io.File

/** Sound lengths for the Sounds tab, computed on an IO worker without creating OpenAL buffers. */
object SoundDurations {

    /** Seconds of audio in [file]: WAV from its header, OGG/MP3 by streaming through the decoder (no full PCM copy). */
    fun of(file: File): Float = when (file.extension.lowercase()) {
        "wav" -> WavDecoder(file).use { it.seconds.toFloat() }
        else -> PcmDecoders.open(file.absolutePath).use(::count)
    }

    fun count(decoder: PcmStreamDecoder): Float {
        val chunk = ShortArray(16_384)
        var samples = 0L
        while (true) {
            val n = decoder.read(chunk)
            if (n <= 0) break
            samples += n
        }
        val perSecond = decoder.channels.toLong() * decoder.sampleRate
        return if (perSecond == 0L) 0f else (samples.toDouble() / perSecond).toFloat()
    }
}
