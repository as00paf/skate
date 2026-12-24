package com.pafoid.skate.engine.assets.pack

import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

class PackIndexStatsTest {

    private fun pack(atlas: String, payload: Int = 100): ByteArray {
        val text = atlas.toByteArray()
        return ByteBuffer.allocate(4 + text.size + payload).putInt(text.size).put(text).array()
    }

    @Test
    fun Measure_ReadsTheAtlasHeaderAndCountsEntries() {
        val bytes = pack("""{"png":[{"path":"a.png"},{"path":"b.png"}]}""")
        var calls = 0
        val stats = PackIndexStats.measure(ByteArrayPackSource(bytes), bytes.size.toLong(), runs = 5) { text ->
            calls++
            assertTrue(text.startsWith("{") && text.endsWith("}"), "only the atlas text is decoded")
            Regex("\"path\"").findAll(text).count()
        }
        assertEquals(6, calls, "one cold decode and five warm ones")
        assertEquals(2, stats.entries)
        assertEquals(bytes.size - 4 - 100, stats.atlasBytes)
        assertEquals(bytes.size.toLong(), stats.packBytes)
        assertNull(stats.startupShare)
        assertFalse(stats.binaryAtlasPays)
    }

    @Test
    fun Measure_OnAPackFile_ReadsOnlyTheHeader(@TempDir dir: File) {
        val atlas = """{"png":[{"path":"a.png"}]}"""
        val file = File(dir, "game.bin").apply { writeBytes(pack(atlas, payload = 1_000_000)) }
        FileChannelPackSource(file).use { source ->
            PackIndexStats.measure(source, file.length(), runs = 3) { 1 }
            assertEquals(4L + atlas.length, source.bytesRead, "start-up reads the index, not the 1 MB of entries")
        }
    }

    @Test
    fun Threshold_IsFivePercentOfStartUp() {
        assertFalse(PackIndexStats(10, 1000, 5000, coldDecodeMs = 5.0, warmDecodeMs = 1.0, startupMs = 100.0).binaryAtlasPays)
        assertTrue(PackIndexStats(10, 1000, 5000, coldDecodeMs = 6.0, warmDecodeMs = 1.0, startupMs = 100.0).binaryAtlasPays)
        assertEquals(0.06, PackIndexStats(10, 1000, 5000, 6.0, 1.0, 100.0).startupShare.orFail(), 1e-9)
    }

    @Test
    fun Format_PrintsSizesTimesAndTheDecision() {
        val text = PackIndexStats(120, 20480, 10L * 1024 * 1024, coldDecodeMs = 12.345, warmDecodeMs = 0.5, startupMs = 1000.0).format()
        assertEquals(
            """
            pack index: 120 entries, 20.0 KB atlas in a 10240.0 KB pack
            atlas decode: cold 12.35 ms, warm median 0.50 ms
            start-up: 1000.00 ms; atlas share 1.23 % (threshold 5 %): keep JSON
            """.trimIndent(),
            text,
        )
        assertEquals(2, PackIndexStats(1, 1, 1, 1.0, 1.0).format().lines().size, "no start-up line when unknown")
    }
}
