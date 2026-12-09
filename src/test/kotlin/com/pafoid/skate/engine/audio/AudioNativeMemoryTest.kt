package com.pafoid.skate.engine.audio

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException

/** AUD-24 (TLG-12 §6 slice 3): the audio runtime allocates through NativeMemory, not org.lwjgl.system. */
class AudioNativeMemoryTest {
    private val root = File("src/main/kotlin/com/pafoid/skate/engine")

    @Test
    fun audioRuntime_DoesNotImportLwjglSystem() {
        val files = File(root, "audio").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() +
            listOf("ecs/systems/AudioSystem.kt", "ecs/components/AudioComponent.kt", "events/AudioEvents.kt")
                .map { File(root, it) }
        assertTrue(files.size > 3, "audio sources not found from ${File(".").absolutePath}")
        val offenders = files.filter { f -> f.readLines().any { it.trimStart().startsWith("import org.lwjgl.system") } }
            .map { it.relativeTo(root).invariantSeparatorsPath }
        assertTrue(offenders.isEmpty(), "use NativeMemory instead of org.lwjgl.system: $offenders")
    }

    @Test
    fun stbVorbisDecoder_MissingFile_ReportsStbError() {
        val e = assertThrows<IOException> { StbVorbisDecoder(File("does-not-exist.ogg").absolutePath) }
        assertTrue(e.message!!.contains("error "), e.message)
    }

    @Test
    fun stbVorbisDecoder_NotOgg_ReportsStbError(@TempDir dir: File) {
        val file = File(dir, "noise.ogg").apply { writeBytes(ByteArray(4096) { (it * 31).toByte() }) }
        val e = assertThrows<IOException> { StbVorbisDecoder(file.absolutePath) }
        assertTrue(e.message!!.contains("stb_vorbis failed"), e.message)
    }
}
