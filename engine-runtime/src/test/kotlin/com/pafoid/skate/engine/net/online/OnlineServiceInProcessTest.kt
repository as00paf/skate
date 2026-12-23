package com.pafoid.skate.engine.net.online

import com.pafoid.skate.online.OnlineService
import com.pafoid.skate.online.api.onlineModule
import com.pafoid.skate.online.store.Board
import com.pafoid.skate.online.store.MemoryStore
import com.pafoid.skate.online.store.SortOrder
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * The real online service (services/online, a test dependency) on a loopback port, and the engine's own
 * client over real HTTP: the two sides agree beyond the golden fixtures.
 */
class OnlineServiceInProcessTest {

    @Test
    fun `the engine client creates an install and posts a score to the service`() = runBlocking {
        val store = MemoryStore()
        store.upsertBoard(Board(GAME, "laps", SortOrder.ASCENDING, 1_000, 600_000, "timeMs"), 0)
        val server = embeddedServer(Netty, port = 0, host = "127.0.0.1") { onlineModule(OnlineService(store)) }
        server.start(wait = false)
        try {
            val port = server.engine.resolvedConnectors().first().port
            val policy = WakePolicy(connectTimeoutMs = 2_000, readTimeoutMs = 5_000, wakeBudgetMs = 0)
            val client = OnlineServiceClient(HttpOnlineHttp("http://127.0.0.1:$port", policy), GAME)

            val install = assertIs<OnlineResult.Ok<OnlineInstall>>(client.createInstall("Racer")).value
            val submitted = client.submit(install.token, "laps", 61_234, listOf(3, 1))
            assertEquals(OnlineResult.Ok(SubmittedScore(rank = 1, best = 61_234, improved = true)), submitted)

            val top = assertIs<OnlineResult.Ok<List<BoardEntry>>>(client.top("laps", 10, install.token)).value
            assertEquals(listOf(BoardEntry(1, "Racer", 61_234, listOf(3, 1), isMe = true)), top)

            val unknown = listOf(client.submit("nobody", "laps", 61_234, emptyList()), client.top("laps", 10, "nobody"))
            assertEquals(List(2) { OnlineFailure.UNAUTHORIZED }, unknown.map { (it as OnlineResult.Failed).kind })
        } finally {
            server.stop(gracePeriodMillis = 0, timeoutMillis = 2_000)
        }
    }

    private companion object {
        const val GAME = "crashbang"
    }
}
