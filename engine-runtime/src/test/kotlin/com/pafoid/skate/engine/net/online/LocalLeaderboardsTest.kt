package com.pafoid.skate.engine.net.online

import com.pafoid.skate.engine.net.online.FakeLeaderboardService.Companion.LAPS
import com.pafoid.skate.engine.net.online.FakeLeaderboardService.Companion.POINTS
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LocalLeaderboardsTest {
    @TempDir
    lateinit var dir: File

    private fun score(score: Long, at: Long, name: String = "Me") = LocalScore(name, score, listOf(1), at)

    @Test
    fun `times rank lowest first and ties keep the earlier score first`() {
        val local = LocalLeaderboards(dir)
        assertEquals(1, local.add(LAPS, score(70_000, 1, "first")))
        assertEquals(1, local.add(LAPS, score(60_000, 2)))
        assertEquals(3, local.add(LAPS, score(70_000, 3, "second")))
        assertEquals(listOf("Me", "first", "second"), local.top(LAPS, 10).map { it.name })
        assertEquals(listOf(1, 2, 3), local.top(LAPS, 10).map { it.rank })
    }

    @Test
    fun `points rank highest first`() {
        val local = LocalLeaderboards(null)
        local.add(POINTS, score(10, 1))
        local.add(POINTS, score(30, 2))
        local.add(POINTS, score(20, 3))
        assertEquals(listOf(30L, 20L, 10L), local.top(POINTS, 10).map { it.score })
        assertEquals(30L, local.best(POINTS)?.score)
    }

    @Test
    fun `only the best entries are kept`() {
        val local = LocalLeaderboards(null)
        repeat(LocalLeaderboards.MAX_ENTRIES) { local.add(POINTS, score(100L + it, it.toLong())) }
        assertEquals(0, local.add(POINTS, score(1, 1_000)), "below every kept entry")
        assertEquals(LocalLeaderboards.MAX_ENTRIES, local.top(POINTS, 1_000).size)
    }

    @Test
    fun `boards survive a restart`() {
        LocalLeaderboards(dir).add(LAPS, score(61_234, 5))
        assertTrue(File(dir, LocalLeaderboards.FILE_NAME).isFile)
        assertEquals(listOf(BoardEntry(1, "Me", 61_234, listOf(1), true)), LocalLeaderboards(dir).top(LAPS, 10))
    }

    @Test
    fun `a damaged file starts empty and says so`() {
        File(dir, LocalLeaderboards.FILE_NAME).writeText("{nope")
        val errors = mutableListOf<String>()
        val local = LocalLeaderboards(dir) { errors += it }
        assertTrue(local.top(LAPS, 10).isEmpty())
        assertEquals(1, errors.size)
        local.add(LAPS, score(61_234, 5))
        assertEquals(1, LocalLeaderboards(dir).top(LAPS, 10).size)
    }
}
