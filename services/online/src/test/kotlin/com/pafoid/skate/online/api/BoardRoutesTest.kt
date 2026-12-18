package com.pafoid.skate.online.api

import com.pafoid.skate.online.FakeClock
import com.pafoid.skate.online.GAME
import com.pafoid.skate.online.json
import com.pafoid.skate.online.seedGame
import com.pafoid.skate.online.testService
import com.pafoid.skate.online.withApi
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BoardRoutesTest {
    private val clock = FakeClock()
    private val service = testService(clock = clock).also { it.store.seedGame() }

    private suspend fun com.pafoid.skate.online.Api.entries(path: String, token: String? = null) =
        call(HttpMethod.Get, path, token = token).json().getValue("entries").jsonArray.map { it.jsonObject }

    @Test
    fun Boards_ListsTheDeclaredBoards() = withApi(service) {
        val body = call(HttpMethod.Get, "/v1/games/$GAME/boards").bodyAsText()
        assertEquals(
            """{"boards":[{"id":"laps","order":"ascending","minScore":1000,"maxScore":600000,"display":"timeMs"},""" +
                """{"id":"points","order":"descending","minScore":0,"maxScore":1000000,"display":"number"}]}""",
            body,
        )
        assertEquals(404, call(HttpMethod.Get, "/v1/games/nope/boards").status.value)
    }

    @Test
    fun Submit_KeepsTheBestScore_AscendingBoard() = withApi(service) {
        val (_, token) = newInstall()
        val first = submit(token, 5000).json()
        assertEquals(1, first.getValue("rank").jsonPrimitive.int)
        assertEquals(true, first.getValue("improved").jsonPrimitive.boolean)
        val worse = submit(token, 6000).json()
        assertEquals(5000, worse.getValue("best").jsonPrimitive.long)
        assertEquals(false, worse.getValue("improved").jsonPrimitive.boolean)
        val better = submit(token, 4000).json()
        assertEquals(4000, better.getValue("best").jsonPrimitive.long)
        assertEquals(true, better.getValue("improved").jsonPrimitive.boolean)
    }

    @Test
    fun Submit_DescendingBoard_HigherIsBetter() = withApi(service) {
        val (_, a) = newInstall("Ada")
        val (_, b) = newInstall("Bob")
        submit(a, 100, "points")
        val r = submit(b, 200, "points").json()
        assertEquals(1, r.getValue("rank").jsonPrimitive.int)
        val top = entries("/v1/games/$GAME/boards/points/top")
        assertEquals(listOf("Bob", "Ada"), top.map { it.getValue("name").jsonPrimitive.content })
    }

    @Test
    fun Ranking_TieRanksTheEarlierScoreFirst() = withApi(service) {
        val (_, late) = newInstall("Late")
        val (_, early) = newInstall("Early")
        submit(early, 5000)
        clock.advance(1000)
        submit(late, 5000)
        val top = entries("/v1/games/$GAME/boards/laps/top")
        assertEquals(listOf("Early", "Late"), top.map { it.getValue("name").jsonPrimitive.content })
        assertEquals(listOf(1, 2), top.map { it.getValue("rank").jsonPrimitive.int })
    }

    @Test
    fun Top_MarksTheCallerAndClampsTheCount() = withApi(service) {
        val tokens = (1..5).map { newInstall("Racer$it").second }
        tokens.forEachIndexed { i, t -> submit(t, 2000L + i) }
        val top = entries("/v1/games/$GAME/boards/laps/top?count=3", tokens[1])
        assertEquals(3, top.size)
        assertEquals(listOf(false, true, false), top.map { it.getValue("isMe").jsonPrimitive.boolean })
        assertEquals(listOf(3, 1), top[0].getValue("details").jsonArray.map { it.jsonPrimitive.int })
        assertEquals(5, entries("/v1/games/$GAME/boards/laps/top?count=1000").size)
        assertEquals(1, entries("/v1/games/$GAME/boards/laps/top?count=0").size)
    }

    @Test
    fun Around_ReturnsTheEntriesAroundTheCaller() = withApi(service) {
        val tokens = (1..9).map { newInstall("Racer$it").second }
        tokens.forEachIndexed { i, t -> submit(t, 2000L + i) }
        val around = entries("/v1/games/$GAME/boards/laps/around?range=2", tokens[4])
        assertEquals(listOf(3, 4, 5, 6, 7), around.map { it.getValue("rank").jsonPrimitive.int })
        assertTrue(around[2].getValue("isMe").jsonPrimitive.boolean)
        val first = entries("/v1/games/$GAME/boards/laps/around?range=2", tokens[0])
        assertEquals(listOf(1, 2, 3, 4, 5), first.map { it.getValue("rank").jsonPrimitive.int })
        val (_, none) = newInstall("NoScore")
        assertEquals(0, entries("/v1/games/$GAME/boards/laps/around", none).size)
        assertEquals(401, call(HttpMethod.Get, "/v1/games/$GAME/boards/laps/around").status.value)
    }

    @Test
    fun Submit_UnknownBoardOrNoToken_IsRefused() = withApi(service) {
        val (_, token) = newInstall()
        assertEquals(404, submit(token, 5000, "nope").status.value)
        assertEquals(401, status(HttpMethod.Post, "/v1/games/$GAME/boards/laps/scores", """{"score":5000}"""))
        val tooMany = """{"score":5000,"details":[1,2,3,4,5,6,7,8,9]}"""
        assertEquals(400, call(HttpMethod.Post, "/v1/games/$GAME/boards/laps/scores", tooMany, token).status.value)
    }

    @Test
    fun Submit_InstallOfAnotherGame_Is403() = withApi(service) {
        service.store.seedGame("other")
        val (_, token) = newInstall(gameId = "other")
        assertEquals(403, submit(token, 5000).status.value)
    }

    @Test
    fun Submit_OutOfBounds_Is422AndFiveInADayLockTheInstall() = withApi(service) {
        val (_, token) = newInstall()
        assertEquals(422, submit(token, 999).status.value)
        assertEquals(422, submit(token, 600_001).status.value)
        repeat(3) { assertEquals(422, submit(token, 1).status.value) }
        val locked = submit(token, 5000)
        assertEquals(403, locked.status.value)
        assertEquals("86400", locked.headers["Retry-After"])
        clock.advance(com.pafoid.skate.online.DAY_MS)
        assertEquals(200, submit(token, 5000).status.value)
    }

    @Test
    fun BannedInstall_LeavesTheBoardsAndCannotSubmit() = withApi(service) {
        val (cheaterId, cheater) = newInstall("Cheater")
        val (_, fair) = newInstall("Fair")
        submit(cheater, 1000)
        submit(fair, 5000)
        service.store.setInstallBanned(java.util.UUID.fromString(cheaterId), true)
        val top = entries("/v1/games/$GAME/boards/laps/top")
        assertEquals(listOf("Fair"), top.map { it.getValue("name").jsonPrimitive.content })
        assertEquals(1, top[0].getValue("rank").jsonPrimitive.int)
        assertEquals(403, submit(cheater, 1000).status.value)
    }
}
