package com.pafoid.skate.engine.net.online

import kotlinx.coroutines.Dispatchers
import org.junit.jupiter.api.AfterEach
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class OnlineTest {
    private val created = mutableListOf<OnlineLeaderboards>()

    private fun start(settings: OnlineSettings, directory: File? = null) =
        Online.start(settings, directory) { s, _, name, log ->
            val options = OnlineOptions(defaultName = name, log = log)
            OnlineLeaderboards(s, null, OnlineFiles.of(null), Dispatchers.Unconfined, options).also { created += it }
        }

    @AfterEach
    fun reset() = Online.shutdown()

    @Test
    fun `a run with the same settings keeps the instance, other settings replace it`() {
        val a = start(OnlineSettings(gameId = "a"))
        assertSame(a, start(OnlineSettings(gameId = "a")))
        assertSame(a, Online.leaderboards)
        val b = start(OnlineSettings(gameId = "b"))
        assertNotSame(a, b)
        assertSame(b, Online.leaderboards)
        assertEquals(2, created.size)
    }

    @Test
    fun `callbacks wait for the pump`() {
        start(OnlineSettings(leaderboards = listOf(FakeLeaderboardService.POINTS)))
        var answer: LeaderboardSubmit? = null
        Online.leaderboards.submit("points", 5) { answer = it }
        assertEquals(null, answer)
        Online.pump()
        assertEquals(LeaderboardSubmit(true, false, 1, true), answer)
    }
}
