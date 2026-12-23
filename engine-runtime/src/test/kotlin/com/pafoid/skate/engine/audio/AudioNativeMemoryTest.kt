package com.pafoid.skate.engine.audio

import com.pafoid.skate.architecture.MainSources
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException

/** The audio runtime allocates through NativeMemory, not org.lwjgl.system. */
class AudioNativeMemoryTest {

    @Test
    fun audioRuntime_DoesNotImportLwjglSystem() {
        val files = MainSources.files("engine/audio") +
            listOf("ecs/systems/AudioSystem.kt", "ecs/components/AudioComponent.kt", "events/AudioEvents.kt")
                .map { MainSources.file("engine/$it") }
        assertTrue(files.size > 3, "audio sources not found from ${File(".").absolutePath}")
        val offenders = files.filter { f -> f.readLines().any { it.trimStart().startsWith("import org.lwjgl.system") } }
            .map { MainSources.relative(it).removePrefix("engine/") }
        assertTrue(offenders.isEmpty(), "use NativeMemory instead of org.lwjgl.system: $offenders")
    }

    @Test
    fun stbVorbisDecoder_MissingFile_ReportsStbError() {
        val e = assertThrows<IOException> { StbVorbisDecoder(File("does-not-exist.ogg").absolutePath) }
        assertTrue(e.message.orFail().contains("error "), e.message)
    }

    @Test
    fun stbVorbisDecoder_NotOgg_ReportsStbError(@TempDir dir: File) {
        val file = File(dir, "noise.ogg").apply { writeBytes(ByteArray(4096) { (it * 31).toByte() }) }
        val e = assertThrows<IOException> { StbVorbisDecoder(file.absolutePath) }
        assertTrue(e.message.orFail().contains("stb_vorbis failed"), e.message)
    }
}
