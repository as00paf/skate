package com.pafoid.skate.engine.render.video

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.io.IOException
import java.util.ServiceLoader

class FfmpegEncoderProviderTest {
    private val probed = ArrayList<List<String>>()
    private val outputs = ArrayList<File>()

    private fun provider(platform: String? = "win64", works: (List<String>) -> Boolean) =
        FfmpegEncoderProvider(platform, { File("tools/ffmpeg") }) { command, output ->
            probed += command
            outputs += output
            works(command)
        }

    @Test
    fun Hardware_IsTriedFirst_AndOnlyOnce() {
        val provider = provider { true }
        val first = provider.create()
        assertEquals("mp4", first?.fileExtension)
        assertNotSame(first, provider.create())
        assertEquals(1, probed.size)
        assertEquals(File("tools/ffmpeg").absolutePath, probed.single().first())
        assertTrue("1" == probed.single().let { it[it.indexOf("-hw_encoding") + 1] })
        assertFalse(outputs.single().exists(), "the test video is deleted")
    }

    @Test
    fun NoH264_FallsBackToWebm() {
        val provider = provider { "libvpx-vp9" in it }
        assertEquals("webm", provider.create()?.fileExtension)
        assertEquals(3, probed.size)
    }

    @Test
    fun NothingWorks_IsNoEncoder() {
        assertNull(provider { false }.create())
        assertNull(provider(platform = null) { true }.create())
        assertNull(FfmpegEncoderProvider("win64", { null }) { _, _ -> true }.create())
    }

    @Test
    fun ProgramThatDoesNotStart_IsTriedOnceAndIsNoEncoder() {
        val provider = provider { throw IOException("missing libva") }
        assertNull(provider.create())
        assertNull(provider.create())
        assertEquals(1, probed.size)
    }

    @Test
    fun DesktopRegistersIt() {
        val found = ServiceLoader.load(VideoEncoderProvider::class.java, javaClass.classLoader).toList()
        assertTrue(found.single() is FfmpegEncoderProvider)
    }
}
