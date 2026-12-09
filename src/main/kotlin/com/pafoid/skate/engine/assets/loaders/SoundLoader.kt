package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.decode.AudioDecoder
import com.pafoid.skate.engine.assets.decode.DecodedAudio
import com.pafoid.skate.engine.assets.decode.PlatformDecoders
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.platform.memory.NativeMemory
import org.lwjgl.openal.AL10.AL_FORMAT_MONO16
import org.lwjgl.openal.AL10.AL_FORMAT_MONO8
import org.lwjgl.openal.AL10.AL_FORMAT_STEREO16
import org.lwjgl.openal.AL10.AL_FORMAT_STEREO8
import org.lwjgl.openal.AL10.alBufferData
import org.lwjgl.openal.AL10.alDeleteBuffers
import org.lwjgl.openal.AL10.alGenBuffers
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/** Loads whole sound files into OpenAL buffers; the platform's [AudioDecoder] decodes them (TLG-12 §6). */
class SoundLoader(
    private val logger: LoggerService,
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
                soundBuffer.bufferId = alGenBuffers()
                alBufferData(soundBuffer.bufferId, alFormat(audio), buffer, audio.sampleRate)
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

    fun delete(sound: SoundBuffer) {
        if (sound.bufferId != -1) alDeleteBuffers(sound.bufferId)
        sound.bufferId = -1
    }

    companion object {
        fun alFormat(audio: DecodedAudio): Int = when {
            audio.channels == 1 && audio.bitsPerSample == 8 -> AL_FORMAT_MONO8
            audio.channels == 1 -> AL_FORMAT_MONO16
            audio.bitsPerSample == 8 -> AL_FORMAT_STEREO8
            else -> AL_FORMAT_STEREO16
        }
    }
}
