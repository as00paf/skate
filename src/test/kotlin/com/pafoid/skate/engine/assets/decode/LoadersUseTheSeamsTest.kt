package com.pafoid.skate.engine.assets.decode

import com.pafoid.skate.engine.assets.data.CubeMap
import com.pafoid.skate.engine.assets.foliage.FoliageMasks
import com.pafoid.skate.engine.assets.loaders.SoundLoader
import com.pafoid.skate.engine.assets.loaders.TextureLoader
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.PixelFormat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.lwjgl.openal.AL10.AL_FORMAT_MONO8
import org.lwjgl.openal.AL10.AL_FORMAT_STEREO16
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/** AST-71: the texture, cube map, mask and sound loaders decode only through the platform seams. */
class LoadersUseTheSeamsTest {
    @TempDir
    lateinit var dir: File

    private val images = FakeImageDecoder()
    private val device = FakeRhiDevice()

    @Test
    fun TextureLoader_DecodesThroughTheImageDecoder_AndFreesThePixelsAfterUpload() {
        val loader = TextureLoader({ images }) { device }
        val data = loader.decodeFromFile(File(dir, "wall.png").path)
        assertEquals(listOf("wall.png" to 4), images.decoded)
        assertEquals(2 to 3, data.width to data.height)
        val texture = loader.upload(data)
        assertEquals(2 to 3, device.textures.single().desc.width to device.textures.single().desc.height)
        assertEquals(listOf(data.pixels), images.freed)
        loader.discard(loader.decodeFromMemory(ByteBuffer.allocateDirect(5)))
        assertEquals("memory:5" to 4, images.decoded.last())
        assertEquals(2, images.freed.size)
        assertEquals(2, texture.width)
    }

    @Test
    fun TextureLoader_ReportsTheDecodersReason() {
        images.fails = true
        val e = assertThrows<IllegalStateException> { TextureLoader({ images }) { device }.decodeFromMemory(ByteBuffer.allocateDirect(1)) }
        assertTrue("fake failure" in e.message!!, e.message)
    }

    @Test
    fun CubeMap_KeepsEachFacesOwnChannels() {
        CubeMap({ images }) { device }.init(Array(6) { File(dir, "sky_$it.jpg").path })
        assertEquals(List(6) { "sky_$it.jpg" to 0 }, images.decoded)
        assertEquals(PixelFormat.RGB8, device.textures.single().desc.format, "the fake gives 3 channels")
        assertEquals(6, images.freed.size)
    }

    @Test
    fun FoliageMasks_DecodeOneGreyChannel() {
        val mask = FoliageMasks.decode(byteArrayOf(1, 2, 3), FakeImageDecoder(fill = 51))!!
        assertEquals(2 to 3, mask.width to mask.height)
        assertEquals(0.2f, mask[1, 2], 1e-3f)
        assertNull(FoliageMasks.decode(byteArrayOf(1), FakeImageDecoder().also { it.fails = true }))
    }

    @Test
    fun SoundLoader_DecodesThroughTheAudioDecoder_AndRefusesOtherFormats() {
        val audio = FakeAudioDecoder()
        val loader = SoundLoader(LoggerService()) { audio }
        val decoded = loader.decode("engine/beep.fake")
        assertEquals(listOf("engine/beep.fake"), audio.decoded)
        assertEquals(1f, decoded.durationInSeconds)
        assertEquals(AL_FORMAT_MONO8, SoundLoader.alFormat(decoded))
        assertEquals(AL_FORMAT_STEREO16, SoundLoader.alFormat(DecodedAudio(ByteArray(4), 2, 16, 44100)))
        assertThrows<IOException> { loader.decode("music.ogg") }
    }

    @Test
    fun Loaders_ImportNoDesktopDecoder() {
        val root = File("src/main/kotlin/com/pafoid/skate/engine/assets")
        val desktop = Regex("""^import (org\.lwjgl\.stb|javax\.sound|javax\.imageio|java\.awt)""")
        val offenders = listOf("loaders/TextureLoader.kt", "loaders/SoundLoader.kt", "data/CubeMap.kt")
            .filter { f -> File(root, f).readLines().any(desktop::containsMatchIn) }
        assertEquals(emptyList<String>(), offenders)
    }
}
