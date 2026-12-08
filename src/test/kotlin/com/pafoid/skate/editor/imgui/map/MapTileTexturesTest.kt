package com.pafoid.skate.editor.imgui.map

import com.pafoid.skate.editor.assetimport.osm.map.TileKey
import com.pafoid.skate.editor.assetstore.CancelToken
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** EDT-71 (AST-17 §3.1): the tile usage policy in code, with no sockets: in view only, 4 at a time, cancel, LRU, retry. */
class MapTileTexturesTest {
    private val ioQueue = ArrayList<() -> Unit>()
    private val loaded = ArrayList<TileKey>()
    private val tokens = HashMap<TileKey, CancelToken>()
    private val released = ArrayList<String>()
    private val discarded = ArrayList<String>()
    private var now = 0L
    private var failing = emptySet<TileKey>()
    private var duringLoad: () -> Unit = {}

    private fun textures(capacity: Int = 256) = MapTileTextures<String, String>(
        load = { key, cancel -> loaded += key; tokens[key] = cancel; duringLoad(); if (key in failing) null else "px$key" },
        upload = { "tex:$it" },
        release = { released += it },
        discard = { discarded += it },
        io = { ioQueue += it },
        main = { it() },
        capacity = capacity,
        clock = { now },
    )

    /** Runs the queued worker jobs (each finishes on "main" right away). */
    private fun runIo() { val jobs = ArrayList(ioQueue); ioQueue.clear(); jobs.forEach { it() } }

    private fun row(n: Int, z: Int = 5) = (0 until n).map { TileKey(z, it, 3) }

    @Test
    fun onlyFourAtATime_InTheOrderAsked() {
        val t = textures()
        val wanted = row(10)
        assertTrue(t.frame(wanted).isEmpty())
        assertEquals(wanted.take(4).toSet(), t.loading)
        runIo()
        assertEquals(wanted.take(4), loaded)
        assertEquals(4, t.frame(wanted).size)
        assertEquals(wanted.subList(4, 8).toSet(), t.loading)
        runIo(); t.frame(wanted); runIo()
        assertEquals(10, t.frame(wanted).size)
        assertEquals(wanted, loaded, "each tile requested once, nearest first")
        // Nothing outside the view was ever requested
        assertTrue(loaded.all { it in wanted })
    }

    @Test
    fun aTileThatLeftTheView_IsCancelled_AndItsPixelsDropped() {
        val t = textures()
        t.frame(row(2))
        t.frame(listOf(TileKey(5, 1, 3))) // tile 0 scrolled away
        assertTrue(TileKey(5, 0, 3) !in t.loading)
        runIo()
        assertEquals(listOf(TileKey(5, 1, 3)), loaded, "the cancelled one is not even fetched")
        assertEquals(1, t.size)
        // The view moves while the tile is downloading: its pixels are dropped instead of uploaded
        t.frame(listOf(TileKey(5, 2, 3)))
        duringLoad = { t.frame(emptyList()) }
        runIo()
        assertTrue(TileKey(5, 2, 3) in loaded)
        assertTrue(tokens.getValue(TileKey(5, 2, 3)).isCancelled)
        assertEquals(listOf("px${TileKey(5, 2, 3)}"), discarded)
        assertEquals(1, t.size)
    }

    @Test
    fun theLeastRecentlyUsedTexture_IsReleasedPastCapacity() {
        val t = textures(capacity = 3)
        val tiles = row(4)
        t.frame(tiles.take(3)); runIo()
        t.frame(listOf(tiles[0])) // touch tile 0
        t.frame(listOf(tiles[3])); runIo()
        assertEquals(3, t.size)
        assertEquals(listOf("tex:px${tiles[1]}"), released)
        t.clear()
        assertEquals(0, t.size)
        assertEquals(4, released.size)
    }

    @Test
    fun aFailedTile_IsRetriedOnlyAfter30Seconds() {
        val key = TileKey(5, 0, 3)
        failing = setOf(key)
        val t = textures()
        t.frame(listOf(key)); runIo()
        t.frame(listOf(key)); runIo()
        assertEquals(1, loaded.size, "no retry storm")
        now += MapTileTextures.RETRY_MS
        failing = emptySet()
        t.frame(listOf(key)); runIo()
        assertEquals(2, loaded.size)
        assertEquals(1, t.frame(listOf(key)).size)
    }
}
