package com.pafoid.skate.engine.net.online

import com.pafoid.skate.engine.net.online.FakeLeaderboardService.Companion.LAPS
import com.pafoid.skate.engine.net.online.FakeLeaderboardService.Companion.POINTS
import com.pafoid.skate.testing.orFail
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class OnlineLeaderboardsTest {
    @TempDir
    lateinit var dir: File

    private val logs = mutableListOf<String>()
    private val settings = OnlineSettings("https://online.example.com", "crashbang", listOf(LAPS, POINTS))
    private val opened = mutableListOf<OnlineLeaderboards>()

    private fun TestScope.service() = FakeLeaderboardService({ testScheduler.currentTime })

    private fun install(at: OnlineSettings = settings) = OnlineIdentityStore(dir).load().installs[at.serviceKey]

    private fun TestScope.leaderboards(
        service: FakeLeaderboardService?,
        directory: File? = dir,
        settings: OnlineSettings = this@OnlineLeaderboardsTest.settings,
    ): OnlineLeaderboards {
        val client = service?.let { OnlineServiceClient(it.http, it.gameId) }
        val options = OnlineOptions(defaultName = { "Player-TEST" }, clock = { testScheduler.currentTime },
            log = { logs += it })
        val context = StandardTestDispatcher(testScheduler)
        return OnlineLeaderboards(settings, client, OnlineFiles.of(directory), context, options)
            .also { opened += it }
    }

    /** Runs the call to its end (or [waitMs] of virtual time) and pumps its callback. */
    private fun <T> TestScope.await(lb: OnlineLeaderboards, waitMs: Long = 0, call: ((T) -> Unit) -> Unit): T {
        var out: T? = null
        call { out = it }
        if (waitMs > 0) advanceTimeBy(waitMs)
        runCurrent()
        lb.pump()
        return assertNotNull(out, "no answer")
    }

    private fun TestScope.submit(lb: OnlineLeaderboards, board: String, score: Long, waitMs: Long = 0) =
        await<LeaderboardSubmit>(lb, waitMs) { lb.submit(board, score, listOf(3, 1), it) }

    private fun TestScope.pending(lb: OnlineLeaderboards): List<PendingScore> {
        var out: List<PendingScore>? = null
        backgroundScope.launch { out = lb.pendingScores() }
        runCurrent()
        return out.orFail()
    }

    private fun TestScope.shutdown() {
        opened.forEach { it.shutdown() }
        runCurrent()
    }

    @Test
    fun `an online submit registers the install, ranks on the service and keeps a local copy`() = runTest {
        val service = service().apply { seed("laps", "Ada", 50_000) }
        val lb = leaderboards(service)

        assertEquals(LeaderboardSubmit(ok = true, online = true, rank = 2, improved = true), submit(lb, "laps", 61_234))

        assertTrue(lb.isOnline)
        assertEquals("Player-TEST", service.nameOf("token-install-1"))
        assertEquals(listOf(50_000L, 61_234L), service.scoresOf("laps"))
        assertTrue(pending(lb).isEmpty())
        assertEquals("token-install-1", install()?.token)
        assertEquals(listOf(61_234L), LocalLeaderboards(dir).top(LAPS, 10).map { it.score })
        shutdown()
    }

    @Test
    fun `offline, scores answer from the local board and persist until the service takes them`() = runTest {
        val service = service().apply { down = true }
        val lb = leaderboards(service)

        assertEquals(LeaderboardSubmit(true, online = false, rank = 1, improved = true), submit(lb, "laps", 70_000))
        assertEquals(LeaderboardSubmit(true, online = false, rank = 1, improved = true), submit(lb, "laps", 65_000))
        assertEquals(LeaderboardSubmit(true, online = false, rank = 2, improved = false), submit(lb, "laps", 68_000))
        assertFalse(lb.isOnline)
        assertEquals(listOf(65_000L), pending(lb).map { it.score }, "only the best pending score per board")
        shutdown()

        service.down = false
        val again = leaderboards(service)
        assertEquals(listOf(65_000L), pending(again).map { it.score })
        again.start()
        runCurrent()
        assertEquals(listOf(65_000L), service.scoresOf("laps"))
        assertTrue(pending(again).isEmpty())
        assertTrue(OnlineIdentityStore(dir).load().pending.isEmpty())
        assertEquals(listOf(65_000L, 68_000L, 70_000L), LocalLeaderboards(dir).top(LAPS, 10).map { it.score })
        shutdown()
    }

    @Test
    fun `a service waking from sleep gets the score in the background after the local answer`() = runTest {
        val service = service().apply { latencyMs = 30_000 }
        val lb = leaderboards(service)

        val r = submit(lb, "points", 1_200, waitMs = OnlineOptions.ANSWER_TIMEOUT_MS + 1)
        assertEquals(LeaderboardSubmit(true, online = false, rank = 1, improved = true), r)
        assertTrue(service.scoresOf("points").isEmpty())

        advanceTimeBy(70_000)
        runCurrent()
        assertEquals(listOf(1_200L), service.scoresOf("points"))
        assertTrue(pending(lb).isEmpty())
        assertTrue(lb.isOnline)
        shutdown()
    }

    @Test
    fun `an unreachable service is retried later without blocking calls`() = runTest {
        val service = service().apply { down = true }
        val lb = leaderboards(service)
        submit(lb, "laps", 70_000)
        val before = testScheduler.currentTime

        val page = await<LeaderboardPage>(lb) { lb.top("laps", 10, it) }
        assertEquals(before, testScheduler.currentTime)
        assertFalse(page.online)

        service.down = false
        advanceTimeBy(OnlineOptions.RETRY_INTERVAL_MS + 1)
        runCurrent()
        assertEquals(listOf(70_000L), service.scoresOf("laps"))
        shutdown()
    }

    @Test
    fun `top reads the service online and the local board offline`() = runTest {
        val service = service().apply { seed("laps", "Ada", 50_000) }
        val lb = leaderboards(service)
        submit(lb, "laps", 61_234)

        val online = await<LeaderboardPage>(lb) { lb.top("laps", 10, it) }
        assertEquals(LeaderboardPage(true, listOf(BoardEntry(1, "Ada", 50_000, emptyList(), false),
            BoardEntry(2, "Player-TEST", 61_234, listOf(3, 1), true))), online)
        assertEquals("/games/crashbang/boards/laps/top?count=10", service.requests.last().path)

        service.down = true
        val offline = await<LeaderboardPage>(lb) { lb.top("laps", 10, it) }
        assertEquals(LeaderboardPage(false, listOf(BoardEntry(1, "Player-TEST", 61_234, listOf(3, 1), true))), offline)
        assertFalse(lb.isOnline)
        shutdown()
    }

    @Test
    fun `around me pages the service around the player's rank`() = runTest {
        val service = service()
        listOf(1_000L, 900L, 700L, 600L).forEachIndexed { i, s -> service.seed("points", "P$i", s) }
        val lb = leaderboards(service)
        submit(lb, "points", 800)

        val page = await<LeaderboardPage>(lb) { lb.aroundMe("points", 1, it) }
        assertTrue(page.online)
        assertEquals(listOf(2 to 900L, 3 to 800L, 4 to 700L), page.entries.map { it.rank to it.score })
        assertEquals(listOf(false, true, false), page.entries.map { it.isMe })
        shutdown()
    }

    @Test
    fun `around me offline pages the local board around the latest score`() = runTest {
        val lb = leaderboards(null)
        listOf(100L, 500L, 300L, 400L, 200L).forEach {
            advanceTimeBy(1)
            submit(lb, "points", it)
        }
        val page = await<LeaderboardPage>(lb) { lb.aroundMe("points", 1, it) }
        assertFalse(page.online)
        assertEquals(listOf(3 to 300L, 4 to 200L, 5 to 100L), page.entries.map { it.rank to it.score })
        assertTrue(page.entries.all { it.isMe && it.name == "Player-TEST" })
        shutdown()
    }

    @Test
    fun `a name set offline is kept and sent when the service answers`() = runTest {
        val service = service()
        val lb = leaderboards(service)
        submit(lb, "laps", 61_234)
        service.down = true

        assertTrue(await<Boolean>(lb) { lb.setName("  Ada   Lovelace ", it) })
        assertEquals("Ada Lovelace", lb.name)
        assertEquals(true, install()?.renamePending)

        service.down = false
        advanceTimeBy(OnlineOptions.RETRY_INTERVAL_MS + 1)
        runCurrent()
        assertEquals("Ada Lovelace", service.nameOf("token-install-1"))
        assertEquals(false, install()?.renamePending)
        shutdown()
    }

    @Test
    fun `a name the service or the rules refuse is reported and not kept`() = runTest {
        val service = service()
        val lb = leaderboards(service)
        submit(lb, "laps", 61_234)
        val sent = service.requests.size

        assertFalse(await<Boolean>(lb) { lb.setName("x", it) })
        assertFalse(await<Boolean>(lb) { lb.setName("Bad<Name>", it) })
        assertEquals(sent, service.requests.size, "checked before asking the service")
        assertFalse(await<Boolean>(lb) { lb.setName("Mr Badword", it) })
        assertEquals("Player-TEST", lb.name)
        assertTrue(await<Boolean>(lb) { lb.setName("Ada", it) })
        assertEquals("Ada", service.nameOf("token-install-1"))
        shutdown()
    }

    @Test
    fun `before the install exists the name goes with the registration`() = runTest {
        val service = service()
        val lb = leaderboards(service)
        assertTrue(await<Boolean>(lb) { lb.setName("Ada", it) })
        assertTrue(service.requests.isEmpty())
        submit(lb, "laps", 61_234)
        assertEquals("Ada", service.nameOf("token-install-1"))
        shutdown()
    }

    @Test
    fun `undeclared boards and scores out of bounds are refused without a request`() = runTest {
        val service = service()
        val lb = leaderboards(service)
        assertEquals(LeaderboardSubmit(false, false, 0, false), submit(lb, "drift", 10))
        assertEquals(LeaderboardSubmit(false, false, 0, false), submit(lb, "laps", 10))
        assertEquals(LeaderboardPage(false, emptyList()), await<LeaderboardPage>(lb) { lb.top("drift", 5, it) })
        assertTrue(service.requests.isEmpty())
        assertTrue(logs.any { "'drift' is not declared" in it }, logs.toString())
        assertTrue(logs.any { "outside 1000..600000" in it }, logs.toString())
        shutdown()
    }

    @Test
    fun `a reset service database registers the install again`() = runTest {
        val service = service()
        val lb = leaderboards(service)
        submit(lb, "laps", 61_234)
        service.forgetInstalls()

        assertEquals(LeaderboardSubmit(true, true, 1, true), submit(lb, "laps", 60_000))
        assertEquals("token-install-2", install()?.token)
        assertEquals(listOf(60_000L), service.scoresOf("laps"))
        shutdown()
    }

    @Test
    fun `reading a board or renaming also replaces a refused identity`() = runTest {
        val service = service()
        val lb = leaderboards(service)
        submit(lb, "laps", 61_234)
        service.forgetInstalls()
        service.seed("laps", "Ada", 50_000)
        val page = await<LeaderboardPage>(lb) { lb.top("laps", 10, it) }
        assertEquals(LeaderboardPage(true, listOf(BoardEntry(1, "Ada", 50_000, emptyList(), false))), page)
        assertEquals("token-install-2", install()?.token)

        service.forgetInstalls()
        advanceTimeBy(OnlineLeaderboards.RENEW_INTERVAL_MS)
        assertTrue(await<LeaderboardPage>(lb) { lb.aroundMe("laps", 2, it) }.online)
        assertEquals("token-install-3", install()?.token)

        service.forgetInstalls()
        advanceTimeBy(OnlineLeaderboards.RENEW_INTERVAL_MS)
        assertTrue(await<Boolean>(lb) { lb.setName("Grace", it) })
        assertEquals("Grace", service.nameOf("token-install-4"))
        assertEquals("token-install-4", install()?.token)
        shutdown()
    }

    @Test
    fun `an outage, a server error or a 401 from something else keeps the identity`() = runTest {
        val service = service()
        val lb = leaderboards(service)
        submit(lb, "laps", 61_234)
        val answers = listOf(OnlineResponse(500, """{"error":"Internal error."}"""), OnlineResponse(503),
            OnlineResponse(429, """{"error":"Too many requests."}""", 1),
            OnlineResponse(403, """{"error":"Banned."}"""),
            OnlineResponse(401, "<html>Sign in to this network</html>"), OnlineResponse(401))
        for (answer in answers) {
            service.intercepted = answer
            submit(lb, "laps", 60_000)
            await<LeaderboardPage>(lb) { lb.top("laps", 10, it) }
            advanceTimeBy(OnlineOptions.RETRY_INTERVAL_MS + 1)
            assertEquals("token-install-1", install()?.token, "after $answer")
        }
        service.intercepted = null
        service.down = true
        submit(lb, "laps", 60_000)
        advanceTimeBy(OnlineLeaderboards.MAX_RETRY_INTERVAL_MS)
        service.down = false
        advanceTimeBy(OnlineLeaderboards.MAX_RETRY_INTERVAL_MS + 1)
        runCurrent()
        assertEquals("token-install-1", install()?.token)
        assertEquals(1, service.installCount())
        assertEquals(listOf(60_000L), service.scoresOf("laps"))
        shutdown()
    }

    @Test
    fun `a service that refuses its own new tokens does not get an install per call`() = runTest {
        val service = service()
        val lb = leaderboards(service)
        submit(lb, "laps", 61_234)
        service.refusesEveryToken = true
        repeat(10) { submit(lb, "laps", 60_000L - it) }
        assertEquals(2, service.installCount())
        assertTrue(await<LeaderboardPage>(lb) { lb.top("laps", 10, it) }.online, "a board needs no identity")
        shutdown()
    }

    @Test
    fun `each service address has its own identity, and going back finds the first`() = runTest {
        val first = service()
        val lb = leaderboards(first)
        submit(lb, "laps", 61_234)
        lb.shutdown()

        val moved = settings.copy(serviceUrl = "https://other.example.com")
        val second = service().apply { seed("laps", "Ada", 50_000) }
        val there = leaderboards(second, settings = moved)
        submit(there, "laps", 62_000)
        assertEquals("POST", second.requests.first().method, "it registers before it sends a token")
        assertTrue(await<Boolean>(there) { there.setName("Grace", it) })
        there.shutdown()

        assertEquals("token-install-1", install()?.token)
        assertEquals("token-install-1", install(moved)?.token)
        val back = leaderboards(first)
        back.start()
        runCurrent()
        assertEquals(1, first.installCount())
        assertEquals("Grace", first.nameOf("token-install-1"), "the new name reaches the first service too")
        shutdown()
    }

    @Test
    fun `a refused join code token is renewed once`() = runTest {
        val service = service()
        val lb = leaderboards(service)
        val tokens = mutableListOf<String?>()
        backgroundScope.launch {
            tokens += lb.installToken()
            tokens += lb.renewToken("token-install-1")
            tokens += lb.renewToken("token-install-1")
            tokens += lb.renewToken("token-install-2")
        }
        runCurrent()
        assertEquals(listOf("token-install-1", "token-install-2", "token-install-2", null), tokens)
        assertEquals("token-install-2", install()?.token)
        shutdown()
    }

    @Test
    fun `without a service everything stays local and is kept on disk`() = runTest {
        val lb = leaderboards(null)
        assertEquals(LeaderboardSubmit(true, false, 1, true), submit(lb, "laps", 70_000))
        assertEquals(LeaderboardSubmit(true, false, 1, true), submit(lb, "laps", 60_000))
        assertFalse(lb.isOnline)
        shutdown()
        val again = leaderboards(null)
        val page = await<LeaderboardPage>(again) { again.top("laps", 1, it) }
        assertEquals(listOf(60_000L), page.entries.map { it.score })
        assertTrue(OnlineIdentityStore(dir).load().installs.isEmpty())
        shutdown()
    }

    @Test
    fun `start checks the declared boards against the service`() = runTest {
        val service = FakeLeaderboardService({ testScheduler.currentTime }, boards = listOf(LAPS))
        val lb = leaderboards(service)
        lb.start()
        runCurrent()
        assertTrue(lb.isOnline)
        assertTrue(logs.any { "points" in it && "sync-boards" in it }, logs.toString())
        shutdown()
    }

    @Test
    fun `the install token for join codes registers on first use`() = runTest {
        val service = service()
        val lb = leaderboards(service)
        var token: String? = null
        backgroundScope.launch { token = lb.installToken() }
        runCurrent()
        assertEquals("token-install-1", token)
        shutdown()
    }
}
