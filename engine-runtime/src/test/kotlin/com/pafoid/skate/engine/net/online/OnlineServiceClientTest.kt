package com.pafoid.skate.engine.net.online

import com.pafoid.skate.testing.orFail
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class OnlineServiceClientTest {
    private val sent = mutableListOf<OnlineRequest>()

    private fun client(response: OnlineResponse) = OnlineServiceClient({ sent += it; response }, "crashbang")

    private fun json(name: String) = Json.parseToJsonElement(ApiFixtures.read(name))

    @Test
    fun `request bodies match the golden fixtures`() = runTest {
        val c = client(OnlineResponse(200, "{}"))
        c.createInstall("Player-7KQ2")
        c.rename("tok", "Ada")
        c.submit("tok", "laps", 61_234, listOf(3, 1))
        assertEquals(json("installs-request.json"), Json.parseToJsonElement(sent[0].body.orFail()))
        assertEquals(json("name-request.json"), Json.parseToJsonElement(sent[1].body.orFail()))
        assertEquals(json("scores-submit-request.json"), Json.parseToJsonElement(sent[2].body.orFail()))
    }

    @Test
    fun `responses in the golden fixtures are read`() = runTest {
        val install = client(OnlineResponse(201, ApiFixtures.read("installs-response.json"))).createInstall("x")
        val token = "q3Zt0b8mXk2N4yQ9vR1sW6eU5pL7aH3cJ0dF8gK2iM4"
        assertEquals(OnlineInstall("0f8b7c1e-2d3a-4b5c-9d6e-7f8091a2b3c4", token, "Player-7KQ2"),
            assertIs<OnlineResult.Ok<OnlineInstall>>(install).value)

        val submitResponse = OnlineResponse(200, ApiFixtures.read("scores-submit-response.json"))
        val submitted = client(submitResponse).submit("t", "laps", 1, emptyList())
        assertEquals(SubmittedScore(4, 61_234, true), assertIs<OnlineResult.Ok<SubmittedScore>>(submitted).value)

        val top = client(OnlineResponse(200, ApiFixtures.read("entries-response.json"))).top("laps", 10)
        val expected = listOf(BoardEntry(1, "Ada", 58_100, listOf(3, 0), false),
            BoardEntry(2, "Player-7KQ2", 61_234, listOf(3, 1), true))
        assertEquals(expected,
            assertIs<OnlineResult.Ok<List<BoardEntry>>>(top).value)

        val boards = client(OnlineResponse(200, ApiFixtures.read("boards-response.json"))).boards()
        assertEquals(listOf(OnlineBoard("laps", BoardOrder.ASCENDING, 1000, 600_000, BoardDisplay.TIME_MS),
            OnlineBoard("points", BoardOrder.DESCENDING, 0, 1_000_000, BoardDisplay.NUMBER)),
            assertIs<OnlineResult.Ok<List<OnlineBoard>>>(boards).value)
    }

    @Test
    fun `routes carry the game, board, query and bearer`() = runTest {
        val c = client(OnlineResponse(200, """{"entries":[]}"""))
        c.top("time trial", 5)
        c.top("laps", 5, token = "tok")
        c.around("tok", "laps", 3)
        assertEquals(OnlineRequest("GET", "/games/crashbang/boards/time%20trial/top?count=5"), sent[0])
        assertEquals("tok", sent[1].bearer)
        assertEquals(OnlineRequest("GET", "/games/crashbang/boards/laps/around?range=3", bearer = "tok"), sent[2])
    }

    @Test
    fun `error statuses map to failure kinds with the service message`() = runTest {
        val error = ApiFixtures.read("error-response.json")
        suspend fun kind(status: Int, retry: Int? = null) =
            client(OnlineResponse(status, error, retry)).top("laps", 1) as OnlineResult.Failed
        assertEquals(OnlineFailure.UNAUTHORIZED, kind(401).kind)
        assertEquals(OnlineFailure.FORBIDDEN, kind(403).kind)
        assertEquals(OnlineFailure.NOT_FOUND, kind(404).kind)
        assertEquals(OnlineFailure.INVALID, kind(422).kind)
        assertEquals(OnlineFailure.INVALID, kind(413).kind)
        val limited = kind(429, 2)
        assertEquals(OnlineFailure.RATE_LIMITED, limited.kind)
        assertEquals(2, limited.retryAfterS)
        assertEquals("Too many requests. Try again in 2 s.", limited.reason)
        assertEquals(OnlineFailure.UNREACHABLE, kind(500).kind)
        val signInPage = client(OnlineResponse(401, "<html>")).top("laps", 1) as OnlineResult.Failed
        assertEquals(OnlineFailure.UNREACHABLE, signInPage.kind)
    }

    @Test
    fun `a network failure or an unreadable answer is unreachable`() = runTest {
        val down = OnlineServiceClient({ throw IOException("timed out") }, "g").boards()
        assertEquals(OnlineFailure.UNREACHABLE, assertIs<OnlineResult.Failed>(down).kind)
        val garbage = client(OnlineResponse(200, "<html>")).boards()
        assertEquals(OnlineFailure.UNREACHABLE, assertIs<OnlineResult.Failed>(garbage).kind)
        assertNull(assertIs<OnlineResult.Failed>(garbage).retryAfterS)
    }

    @Test
    fun `admin calls create the game then upsert each board`() = runTest {
        val c = client(OnlineResponse(204))
        val settings = OnlineSettings("https://x.example", "crashbang", listOf(FakeLeaderboardService.LAPS))
        val report = OnlineBoardSync.sync(c, "admin", settings)
        assertEquals(listOf("laps"), report.synced)
        assertEquals(OnlineRequest("PUT", "/admin/games/crashbang", bearer = "admin"), sent[0])
        assertEquals("/admin/games/crashbang/boards/laps", sent[1].path)
        val upsert = """{"order":"ascending","minScore":1000,"maxScore":600000,"display":"timeMs"}"""
        assertEquals(Json.parseToJsonElement(upsert), Json.parseToJsonElement(sent[1].body.orFail()))
    }

    @Test
    fun `clearing a board deletes its scores and needs the service's own answer`() = runTest {
        val cleared = client(OnlineResponse(200, ApiFixtures.read("scores-clear-response.json")))
            .clearScores("admin", "laps")
        assertEquals(OnlineResult.Ok(12), cleared)
        val path = "/admin/games/crashbang/boards/laps/scores"
        assertEquals(listOf(OnlineRequest("DELETE", path, bearer = "admin")), sent)
        val other = client(OnlineResponse(200, "{}")).clearScores("admin", "laps")
        assertEquals(OnlineFailure.UNREACHABLE, assertIs<OnlineResult.Failed>(other).kind)
    }

    @Test
    fun `board sync stops at the first failure`() = runTest {
        val report = OnlineBoardSync.sync(client(OnlineResponse(401, ApiFixtures.read("error-response.json"))), "bad",
            OnlineSettings("https://x.example", "g", listOf(FakeLeaderboardService.LAPS)))
        assertEquals(OnlineFailure.UNAUTHORIZED, report.failure?.kind)
        assertEquals(1, sent.size)
    }
}
