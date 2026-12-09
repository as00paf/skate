package com.pafoid.skate.engine.assets

import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.loaders.SoundLoader
import com.pafoid.skate.engine.audio.AudioDevice
import com.pafoid.skate.engine.core.LoggerService
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/** AST-75: assets free sound buffers through the [AudioDevice] seam (AUD-25), never OpenAL directly. */
class AssetsAudioDeviceTest {
    private val device = mockk<AudioDevice>(relaxed = true)

    @Test
    fun SoundBuffer_DeletesOnItsDevice_Once() {
        val sound = SoundBuffer("a.wav").apply { bufferId = 4 }
        sound.delete(device)
        sound.delete(device)
        verify(exactly = 1) { device.deleteBuffer(4) }
        assertEquals(-1, sound.bufferId)
    }

    @Test
    fun SoundLoader_FreesAReplacedBuffer_OnItsDevice() {
        val loader = SoundLoader(LoggerService(), device)
        loader.deleteBuffer(9)
        loader.deleteBuffer(-1)
        verify(exactly = 1) { device.deleteBuffer(any()) }
        verify { device.deleteBuffer(9) }
    }

    @Test
    fun NoAssetFile_ImportsOpenAl() {
        val root = File("src/main/kotlin/com/pafoid/skate/engine")
        val offenders = (File(root, "assets").walkTopDown().filter { it.isFile && it.extension == "kt" } +
            listOf("AssetsPacker.kt", "AssetsResolver.kt", "ProjectExporter.kt").map { File(root, "utils/$it") })
            .filter { "org.lwjgl.openal" in it.readText() }.map { it.relativeTo(root).invariantSeparatorsPath }.toList()
        assertEquals(emptyList<String>(), offenders)
    }
}
