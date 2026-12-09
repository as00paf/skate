package com.pafoid.skate.engine.assets.navigation

import com.pafoid.skate.engine.gameplay.navigation.NavGrid
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/** AST-74: the baked `.nav` format round-trips a grid and refuses what it cannot read. */
class NavFormatTest {
    @TempDir
    lateinit var dir: File

    companion object {
        /** 2 x 2 columns: one floor, a floor under a platform, an empty column, a raised step. */
        fun grid() = NavGrid(
            originX = -1f, originZ = 2f, cellSize = 0.5f, sizeX = 2, sizeZ = 2, stepHeight = 0.4f,
            columnStart = intArrayOf(0, 1, 3, 3, 4), spanY = floatArrayOf(0f, 0f, 2f, 0.3f),
            walkable = booleanArrayOf(true, true, false, true), sourceHash = 0x1234_5678_9ABCL,
        )

        fun assertSameGrid(expected: NavGrid, actual: NavGrid) {
            assertEquals(listOf(expected.originX, expected.originZ, expected.cellSize, expected.stepHeight), listOf(actual.originX, actual.originZ, actual.cellSize, actual.stepHeight))
            assertEquals(expected.sizeX to expected.sizeZ, actual.sizeX to actual.sizeZ)
            assertEquals(expected.sourceHash, actual.sourceHash)
            for (z in 0 until expected.sizeZ) for (x in 0 until expected.sizeX) assertEquals(expected.spans(x, z), actual.spans(x, z))
            assertArrayEquals(FloatArray(expected.spanCount, expected::spanHeight), FloatArray(actual.spanCount, actual::spanHeight))
            assertArrayEquals(expected.walkable, actual.walkable)
        }
    }

    @Test
    fun Grid_RoundTrips_AndStillConnects() {
        val back = NavFormat.decode(NavFormat.encode(grid()))
        assertSameGrid(grid(), back)
        assertEquals(3, back.connected(0, 1, 1), "the floor steps onto the raised span")
        assertEquals(-1, back.connected(0, 0, 1), "the empty column")
        assertEquals(1, back.connected(0, 1, 0), "the ground under the platform, not the platform")
    }

    @Test
    fun Header_IsMagicThenVersion() {
        val bytes = NavFormat.encode(grid())
        assertEquals("SKNV", String(bytes, 0, 4, Charsets.US_ASCII))
        assertEquals(NavFormat.VERSION, ByteBuffer.wrap(bytes, 4, 4).int)
    }

    @Test
    fun NewerVersion_NotANavFile_AndCutShort_AreRefused() {
        val bytes = NavFormat.encode(grid())
        val newer = bytes.copyOf().also { ByteBuffer.wrap(it).putInt(4, NavFormat.VERSION + 1) }
        assertTrue("newer" in assertThrows<IOException> { NavFormat.decode(newer) }.message!!)
        assertThrows<IOException> { NavFormat.decode("{ \"json\": true }".toByteArray()) }
        assertThrows<IOException> { NavFormat.decode(bytes.copyOf(bytes.size - 6)) }
    }

    @Test
    fun Write_ReplacesTheFileWholeAndLeavesNoTemporary() {
        val file = File(dir, "Scenes/Main.nav")
        NavFormat.write(file, grid())
        NavFormat.write(file, grid())
        assertSameGrid(grid(), NavFormat.decode(file.readBytes()))
        assertFalse(File(dir, "Scenes/Main.nav.part").exists())
    }
}
