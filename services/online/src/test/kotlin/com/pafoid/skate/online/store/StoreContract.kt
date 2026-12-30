package com.pafoid.skate.online.store

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The behavior every [Store] shares; [MemoryStoreTest] and [PostgresStoreTest] run it. */
abstract class StoreContract {
    abstract val store: Store

    private val laps = Board("g", "laps", SortOrder.ASCENDING, 0, 1_000_000, "timeMs")
    private val points = Board("g", "points", SortOrder.DESCENDING, 0, 1_000_000, "number")

    private fun install(name: String, game: String = "g"): UUID {
        val id = UUID.randomUUID()
        store.createInstall(id, game, "hash-$name", name, 0)
        return id
    }

    private fun seed() {
        store.upsertBoard(laps, 0)
        store.upsertBoard(points, 0)
    }

    @Test
    fun Boards_UpsertCreatesTheGame_AndUpdatesInPlace() {
        assertFalse(store.gameExists("g"))
        seed()
        assertTrue(store.gameExists("g"))
        store.upsertBoard(laps.copy(maxScore = 50, display = "number"), 1)
        assertEquals(listOf(laps.copy(maxScore = 50, display = "number"), points), store.boards("g"))
        assertEquals(points, store.board("g", "points"))
        assertNull(store.board("g", "nope"))
        assertEquals(emptyList(), store.boards("other"))
        store.upsertGame("g", 5)
        store.upsertGame("solo", 5)
        assertTrue(store.gameExists("solo"))
    }

    @Test
    fun Installs_LookUpByTokenHash_RenameAndBan() {
        seed()
        val id = install("Ada")
        assertEquals(Install(id, "g", "Ada", banned = false), store.installByTokenHash("hash-Ada"))
        assertNull(store.installByTokenHash("hash-nobody"))
        store.rename(id, "Grace")
        assertEquals("Grace", store.installByTokenHash("hash-Ada")?.name)
        assertTrue(store.setInstallBanned(id, true))
        assertEquals(true, store.installByTokenHash("hash-Ada")?.banned)
        assertFalse(store.setInstallBanned(UUID.randomUUID(), true))
    }

    @Test
    fun Submit_KeepsTheBestPerInstall() {
        seed()
        val id = install("Ada")
        assertEquals(SubmitResult(500, true), store.submit(laps, id, 500, listOf(1, 2), 10))
        assertEquals(SubmitResult(500, false), store.submit(laps, id, 600, emptyList(), 20))
        val tie = store.submit(laps, id, 500, emptyList(), 30)
        assertEquals(SubmitResult(500, false), tie, "a tie is not an improvement")
        assertEquals(SubmitResult(400, true), store.submit(laps, id, 400, listOf(7), 40))
        assertEquals(listOf(ScoreEntry(1, id, "Ada", 400, listOf(7))), store.page(laps, 0, 10))
        assertEquals(SubmitResult(10, true), store.submit(points, id, 10, emptyList(), 50))
        assertEquals(SubmitResult(10, false), store.submit(points, id, 5, emptyList(), 60))
    }

    @Test
    fun Ranking_ScoreThenEarlierThenId_BannedLeftOut() {
        seed()
        val a = install("A")
        val b = install("B")
        val c = install("C")
        val d = install("D")
        store.submit(laps, a, 300, emptyList(), 10)
        store.submit(laps, b, 200, emptyList(), 20)
        store.submit(laps, c, 300, emptyList(), 5)
        store.submit(laps, d, 100, emptyList(), 1)
        assertEquals(listOf("D", "B", "C", "A"), store.page(laps, 0, 10).map { it.name })
        assertEquals(listOf(1, 2, 3, 4), listOf(d, b, c, a).map { store.rank(laps, it) })
        assertEquals(listOf(3, 4), store.page(laps, 2, 5).map { it.rank })
        store.setInstallBanned(d, true)
        assertEquals(listOf("B", "C", "A"), store.page(laps, 0, 10).map { it.name })
        assertNull(store.rank(laps, d))
        assertEquals(1, store.rank(laps, b))
        assertNull(store.rank(points, a))
    }

    @Test
    fun Ranking_SameScoreSameTime_OrderedByIdConsistently() {
        seed()
        val ids = (1..4).map { install("R$it") }
        ids.forEach { store.submit(points, it, 50, emptyList(), 7) }
        val page = store.page(points, 0, 10)
        assertEquals(ids.toSet(), page.map { it.installId }.toSet())
        page.forEach { assertEquals(it.rank, store.rank(points, it.installId)) }
    }

    @Test
    fun ClearScores_OnlyThatBoardOfThatGame_ThenANewScoreCounts() {
        seed()
        val otherGame = laps.copy(gameId = "other")
        store.upsertBoard(otherGame, 0)
        val a = install("A")
        val b = install("B")
        val banned = install("Banned")
        val elsewhere = install("Elsewhere", "other")
        store.submit(laps, a, 300, emptyList(), 10)
        store.submit(laps, b, 200, emptyList(), 10)
        store.submit(laps, banned, 100, emptyList(), 10)
        store.setInstallBanned(banned, true)
        store.submit(points, a, 50, emptyList(), 10)
        store.submit(otherGame, elsewhere, 400, emptyList(), 10)

        assertEquals(3, store.clearScores(laps), "a banned install's score goes too")
        assertEquals(emptyList(), store.page(laps, 0, 10))
        assertNull(store.rank(laps, a))
        assertEquals(0, store.clearScores(laps))

        assertEquals(laps, store.board("g", "laps"))
        assertEquals(listOf("A"), store.page(points, 0, 10).map { it.name })
        assertEquals(listOf("Elsewhere"), store.page(otherGame, 0, 10).map { it.name })
        assertEquals(true, store.installByTokenHash("hash-Banned")?.banned)
        assertEquals(SubmitResult(900, true), store.submit(laps, a, 900, emptyList(), 20), "worse than the old best")
        assertEquals(1, store.rank(laps, a))
    }

    @Test
    fun IpBans_AddAndRemove() {
        store.setIpBanned("203.0.113.1", true, 0)
        store.setIpBanned("203.0.113.1", true, 1)
        store.setIpBanned("203.0.113.2", true, 1)
        store.setIpBanned("203.0.113.2", false, 2)
        assertEquals(setOf("203.0.113.1"), store.ipBans())
        assertTrue(store.ping())
    }
}

class MemoryStoreTest : StoreContract() {
    override val store = MemoryStore()
}
