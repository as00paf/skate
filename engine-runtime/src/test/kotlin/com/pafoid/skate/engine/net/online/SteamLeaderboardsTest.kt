package com.pafoid.skate.engine.net.online

import com.pafoid.skate.engine.net.online.FakeLeaderboardService.Companion.LAPS
import com.pafoid.skate.engine.net.online.FakeLeaderboardService.Companion.POINTS
import com.pafoid.skate.engine.platform.LeaderboardDisplay
import com.pafoid.skate.engine.platform.LeaderboardOrder
import com.pafoid.skate.engine.platform.NoOpPlatformServices
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SteamLeaderboardsTest {
    @TempDir
    lateinit var dir: File

    private val steam = FakeSteamBoards(names = mapOf(FakeSteamBoards.ME to "Myself", 2L to "Rival", 3L to "Third"))
    private val logs = ArrayList<String>()
    private val settings =
        OnlineSettings(leaderboards = listOf(LAPS, POINTS), leaderboardBackend = LeaderboardBackend.STEAM)
    private var now = 1_000L
    private val boards = SteamLeaderboards(settings, steam, LocalLeaderboards(null), "Myself", { now++ }, logs::add)

    @AfterEach
    fun reset() = Online.shutdown()

    /** Runs Steam's callbacks, then the game's. */
    private fun frame() {
        steam.update()
        boards.pump()
    }

    private fun submit(board: String, score: Long, details: List<Int> = emptyList()): LeaderboardSubmit {
        var r: LeaderboardSubmit? = null
        boards.submit(board, score, details) { r = it }
        frame()
        return r.orFail()
    }

    private fun top(board: String, count: Int = 10): LeaderboardPage {
        var r: LeaderboardPage? = null
        boards.top(board, count) { r = it }
        frame()
        return r.orFail()
    }

    private fun around(board: String, range: Int): LeaderboardPage {
        var r: LeaderboardPage? = null
        boards.aroundMe(board, range) { r = it }
        frame()
        return r.orFail()
    }

    @Test
    fun `scores go to a Steam board created with the declared order and display`() {
        assertFalse(boards.isOnline)
        assertEquals(LeaderboardSubmit(true, true, 1, true), submit("laps", 60_000, listOf(1, 2)))
        assertTrue(boards.isOnline)
        steam.seed("laps", 2L, 50_000)
        assertEquals(LeaderboardSubmit(true, true, 2, false), submit("laps", 70_000), "Steam keeps the best")
        assertEquals(LeaderboardSubmit(true, true, 1, true), submit("laps", 40_000))
        submit("points", 5)
        assertEquals(LeaderboardOrder.ASCENDING, steam.boards.getValue("laps").order)
        assertEquals(LeaderboardDisplay.TIME_MILLISECONDS, steam.boards.getValue("laps").display)
        assertEquals(LeaderboardOrder.DESCENDING, steam.boards.getValue("points").order)
        assertEquals(LeaderboardDisplay.NUMERIC, steam.boards.getValue("points").display)
    }

    @Test
    fun `pages carry Steam names, details and the local player`() {
        steam.seed("points", 2L, 900)
        steam.seed("points", 3L, 100)
        submit("points", 500, listOf(7))
        val page = top("points")
        assertTrue(page.online)
        assertEquals(listOf(
            BoardEntry(1, "Rival", 900, emptyList(), false),
            BoardEntry(2, "Myself", 500, listOf(7), true),
            BoardEntry(3, "Third", 100, emptyList(), false)), page.entries)
        assertEquals(listOf("Rival"), top("points", 1).entries.map { it.name })
        assertEquals(listOf("Myself"), around("points", 0).entries.map { it.name })
        assertEquals(listOf(1, 2, 3), around("points", 1).entries.map { it.rank })
    }

    @Test
    fun `without Steam the local board answers and the best score is sent when Steam answers again`() {
        steam.reachable = false
        assertEquals(LeaderboardSubmit(true, false, 1, true), submit("points", 300))
        assertEquals(LeaderboardSubmit(true, false, 1, true), submit("points", 400))
        assertEquals(LeaderboardSubmit(true, false, 3, false), submit("points", 100))
        val offline = top("points")
        assertFalse(offline.online)
        assertEquals(listOf(400L, 300L, 100L), offline.entries.map { it.score })
        assertTrue(offline.entries.all { it.isMe && it.name == "Myself" })
        assertEquals(emptyList(), steam.uploads)

        steam.reachable = true
        assertTrue(top("points").online)
        steam.update()
        assertEquals(listOf("points" to 400), steam.uploads, "only the best waiting score is sent")
        assertEquals(listOf(400L), top("points").entries.map { it.score })
    }

    @Test
    fun `undeclared boards, out of bounds and over-int scores are refused without calling Steam`() {
        val wide = OnlineBoard("wide", maxScore = Long.MAX_VALUE)
        val wideSettings = settings.copy(leaderboards = listOf(wide, POINTS))
        val b = SteamLeaderboards(wideSettings, steam, LocalLeaderboards(null), "Myself")
        val answers = ArrayList<LeaderboardSubmit>()
        b.submit("nope", 1) { answers += it }
        b.submit("points", 2_000_000) { answers += it }
        b.submit("wide", Int.MAX_VALUE + 1L) { answers += it }
        b.submit("points", 1, List(9) { it }) { answers += it }
        var page: LeaderboardPage? = null
        b.top("nope") { page = it }
        steam.update(); b.pump()
        assertEquals(List(4) { LeaderboardSubmit(false, false, 0, false) }, answers)
        assertEquals(LeaderboardPage(false, emptyList()), page)
        assertEquals(emptyList(), steam.uploads)
    }

    @Test
    fun `callbacks wait for the pump and names stay local`() {
        var r: LeaderboardSubmit? = null
        boards.submit("points", 5) { r = it }
        steam.update()
        assertNull(r)
        boards.pump()
        assertEquals(true, r?.ok)
        var renamed: Boolean? = null
        boards.setName("Shredder") { renamed = it }
        boards.setName("   ") { }
        boards.pump()
        assertEquals(true, renamed)
        assertEquals("Shredder", boards.name)
        steam.reachable = false
        submit("points", 6)
        assertEquals("Shredder", top("points").entries.first().name, "the local board shows the chosen name")
    }

    @Test
    fun `the project setting picks the backend and Steam is used only when it runs`() {
        val steamPlatform = FakeSteamPlatform()
        assertIs<SteamLeaderboards>(LeaderboardBackends.create(settings, dir, steamPlatform))
        val service = settings.copy(leaderboardBackend = LeaderboardBackend.SERVICE)
        assertIs<OnlineLeaderboards>(LeaderboardBackends.create(service, dir, steamPlatform)).shutdown()
        val log = ArrayList<String>()
        assertIs<OnlineLeaderboards>(LeaderboardBackends.create(settings, dir, NoOpPlatformServices(), log = log::add))
            .shutdown()
        val expected = "Online: Steam leaderboards are selected but Steam is not running; using the local board"
        assertEquals(listOf(expected), log)
    }

    @Test
    fun `a run on Steam replaces the instance started without it`() {
        val withoutSteam = Online.start(settings, null, platform = NoOpPlatformServices())
        assertIs<OnlineLeaderboards>(withoutSteam)
        val platform = FakeSteamPlatform()
        val onSteam = Online.start(settings, null, defaultName = { "SteamPlayer" }, platform = platform)
        assertNotSame(withoutSteam, onSteam)
        assertSame(onSteam, Online.start(settings, null, platform = platform))
        assertSame(onSteam, Online.leaderboards)
        Online.leaderboards.submit("points", 42)
        platform.update()
        assertEquals(listOf("points" to 42), platform.boards.uploads)
        assertEquals("SteamPlayer", Online.leaderboards.name)
    }

    @Test
    fun `the backend is saved by its wire name and defaults to the service`() {
        val text = Json.encodeToString(OnlineSettings.serializer(), settings)
        assertTrue("\"leaderboardBackend\":\"steam\"" in text, text)
        assertEquals(settings, Json.decodeFromString(OnlineSettings.serializer(), text))
        val empty = Json.decodeFromString(OnlineSettings.serializer(), "{}")
        assertEquals(LeaderboardBackend.SERVICE, empty.leaderboardBackend)
    }
}
