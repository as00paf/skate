package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/** AUD-14: sound import settings in the `.meta` sidecar. */
class SoundImportSettingsTest {

    private val dir = createTempDirectory("aud14").toFile()

    @AfterEach
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun `settings survive a round trip through the sidecar keys`() {
        val settings = SoundImportSettings(StreamMode.ALWAYS, BusId.MUSIC, loopStart = 1.5f, loopEnd = 12.25f)
        assertEquals(settings, SoundImportSettings.from(settings.toSettings()))
    }

    @Test
    fun `missing or unreadable keys fall back to the defaults`() {
        assertEquals(SoundImportSettings(), SoundImportSettings.from(emptyMap()))
        val broken = mapOf(
            SoundImportSettings.STREAM_MODE to "sometimes",
            SoundImportSettings.DEFAULT_BUS to "",
            SoundImportSettings.LOOP_START to "abc",
        )
        assertEquals(SoundImportSettings(), SoundImportSettings.from(broken))
    }

    @Test
    fun `sanitized clamps negative times and drops an end that is not after the start`() {
        assertEquals(SoundImportSettings(loopStart = 0f, loopEnd = 3f), SoundImportSettings(loopStart = -2f, loopEnd = 3f).sanitized())
        assertEquals(SoundImportSettings(loopStart = 4f, loopEnd = 0f), SoundImportSettings(loopStart = 4f, loopEnd = 2f).sanitized())
        assertTrue(SoundImportSettings(loopStart = 4f, loopEnd = 2f).invalidLoopRegion)
        assertFalse(SoundImportSettings(loopStart = 4f, loopEnd = 0f).invalidLoopRegion)
    }

    @Test
    fun `loop frames convert seconds and clamp to the buffer`() {
        val s = SoundImportSettings(loopStart = 1f, loopEnd = 2f)
        assertEquals(LoopFrames(44_100, 88_200), s.loopFrames(44_100, 1_000_000))
        assertEquals(LoopFrames(44_100, 50_000), s.loopFrames(44_100, 50_000))
        // End 0 = end of the buffer, or of the stream when its length is unknown.
        assertEquals(LoopFrames(44_100, 100_000), SoundImportSettings(loopStart = 1f).loopFrames(44_100, 100_000))
        assertEquals(LoopFrames(44_100, Long.MAX_VALUE), SoundImportSettings(loopStart = 1f).loopFrames(44_100, null))
    }

    @Test
    fun `no loop frames without a region or when it is empty`() {
        assertNull(SoundImportSettings().loopFrames(44_100, 100_000))
        assertNull(SoundImportSettings(loopStart = 5f).loopFrames(44_100, 100_000)) // starts after the end
        assertNull(SoundImportSettings(loopStart = 1f).loopFrames(0, 100_000))
    }

    @Test
    fun `applyTo keeps the guid and other keys of the sidecar`() {
        val meta = AssetMeta(guid = AssetId.generate(), importer = "sound", settings = mapOf("other" to "x"))
        val written = SoundImportSettings(defaultBus = BusId.UI).applyTo(meta)
        assertEquals(meta.guid, written.guid)
        assertEquals("x", written.settings["other"])
        assertEquals("UI", written.settings[SoundImportSettings.DEFAULT_BUS])
    }

    @Test
    fun `read returns the sidecar settings, and the defaults without one`() {
        val sound = File(dir, "music.ogg").apply { writeBytes(ByteArray(1)) }
        assertEquals(SoundImportSettings(), SoundImportSettings.read(sound))
        val settings = SoundImportSettings(StreamMode.NEVER, BusId.SFX, 0.5f, 0f)
        AssetMeta.write(sound, settings.applyTo(AssetMeta(guid = AssetId.generate())))
        assertEquals(settings, SoundImportSettings.read(sound))
    }

    @Test
    fun `isSound matches the playable extensions`() {
        assertTrue(SoundImportSettings.isSound(File("a/B.WAV")))
        assertTrue(SoundImportSettings.isSound(File("b.ogg")))
        assertTrue(SoundImportSettings.isSound(File("c.mp3")))
        assertFalse(SoundImportSettings.isSound(File("c.mp3.meta")))
    }

    @Test
    fun `the cache reads a sidecar again only when it changed`() {
        var stamp = 1L
        var reads = 0
        val cache = SoundImportSettingsCache(read = { reads++; SoundImportSettings(loopStart = reads.toFloat()) }, stamp = { stamp })
        assertEquals(1f, cache.get("a.ogg").loopStart)
        assertEquals(1f, cache.get("a.ogg").loopStart)
        assertEquals(1, reads)
        stamp = 2L
        assertEquals(2f, cache.get("a.ogg").loopStart)
        assertEquals(SoundImportSettings(), cache.get(""))
    }
}
