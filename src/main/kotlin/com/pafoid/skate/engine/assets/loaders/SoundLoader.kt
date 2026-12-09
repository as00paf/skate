package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.decode.AudioDecoder
import com.pafoid.skate.engine.assets.decode.DecodedAudio
import com.pafoid.skate.engine.assets.decode.PlatformDecoders
import com.pafoid.skate.engine.audio.Al
import com.pafoid.skate.engine.audio.AudioDevice
import com.pafoid.skate.engine.audio.AudioDevices
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.platform.memory.NativeMemory
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/**
 * Loads whole sound files into static buffers of [device] (AUD-25); the platform's [AudioDecoder] decodes them
 * (TLG-12 §6).
 */
class SoundLoader(
    private val logger: LoggerService,
    private val device: AudioDevice = AudioDevices.default,
    private val decoder: () -> AudioDecoder = { PlatformDecoders.audio },
) {
    fun load(filePath: String): SoundBuffer {
        val file = File(filePath)
        if (!file.exists()) {
            logger.log("SoundBuffer: File not found '$filePath'", LogLevel.ERROR)
            throw FileNotFoundException(filePath)
        }

        try {
            val audio = decode(file.path)
            logger.log(
                "SoundBuffer: Loaded '${file.path}' - ${audio.channels} channels, ${audio.sampleRate}Hz, ${audio.bitsPerSample} bits",
                LogLevel.INFO
            )
            val soundBuffer = SoundBuffer(file.path)
            soundBuffer.durationInSeconds = audio.durationInSeconds
            val buffer = NativeMemory.alloc(audio.pcm.size)
            try {
                buffer.put(audio.pcm).flip()
                soundBuffer.bufferId = device.genBuffer()
                device.bufferData(soundBuffer.bufferId, alFormat(audio), buffer, audio.sampleRate)
            } finally {
                NativeMemory.free(buffer)
            }
            return soundBuffer
        } catch (e: Exception) {
            logger.logError("SoundBuffer: Exception loading '$filePath'", e)
            throw e
        }
    }

    /** [path] decoded without touching OpenAL; an [IOException] for a format the platform cannot read. */
    fun decode(path: String): DecodedAudio {
        val decoder = decoder()
        val extension = File(path).extension.lowercase()
        if (extension !in decoder.extensions) {
            logger.log("SoundBuffer: Unsupported format '$extension' for '$path'", LogLevel.ERROR)
            throw IOException("Unsupported format '$extension' for '$path'")
        }
        return decoder.decode(path)
    }

    /** A WAV file decoded without touching OpenAL (24/32-bit input is converted to 16-bit). */
    fun decodeWav(file: File): DecodedAudio = decode(file.path)

    fun delete(sound: SoundBuffer) = sound.delete(device)

    /** Frees buffer [id] (-1: none), e.g. the one a hot reload replaced. */
    fun deleteBuffer(id: Int) {
        if (id != -1) device.deleteBuffer(id)
    }

    companion object {
        fun alFormat(audio: DecodedAudio): Int = when {
            audio.channels == 1 && audio.bitsPerSample == 8 -> Al.FORMAT_MONO8
            audio.channels == 1 -> Al.FORMAT_MONO16
            audio.bitsPerSample == 8 -> Al.FORMAT_STEREO8
            else -> Al.FORMAT_STEREO16
        }
    }
}
