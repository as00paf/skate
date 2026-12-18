package com.pafoid.skate.online.api

import com.pafoid.skate.online.ADMIN
import com.pafoid.skate.online.GAME
import com.pafoid.skate.online.seedGame
import com.pafoid.skate.online.testService
import com.pafoid.skate.online.withApi
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AdminRoutesTest {
    private val board = """{"order":"ascending","minScore":1000,"maxScore":600000,"display":"timeMs"}"""

    @Test
    fun BoardUpsert_CreatesTheGameAndUpdatesTheBoard() {
        val service = testService()
        withApi(service) {
            val r = call(HttpMethod.Put, "/v1/admin/games/$GAME/boards/laps", board, ADMIN)
            assertEquals(200, r.status.value, r.bodyAsText())
            assertTrue(service.store.gameExists(GAME))
            val changed = """{"order":"descending","minScore":0,"maxScore":10,"display":"number"}"""
            call(HttpMethod.Put, "/v1/admin/games/$GAME/boards/laps", changed, ADMIN)
            assertEquals(10, service.store.board(GAME, "laps")?.maxScore)
            assertEquals(204, call(HttpMethod.Put, "/v1/admin/games/racing", token = ADMIN).status.value)
            assertTrue(service.store.gameExists("racing"))
        }
    }

    @Test
    fun BoardUpsert_InvalidDeclarations_Are400() = withApi(testService()) {
        for (bad in listOf(
            """{"order":"up","minScore":0,"maxScore":1}""",
            """{"order":"ascending","minScore":5,"maxScore":1}""",
            """{"order":"ascending","minScore":0,"maxScore":1,"display":"stars"}""",
        )) {
            assertEquals(400, call(HttpMethod.Put, "/v1/admin/games/$GAME/boards/laps", bad, ADMIN).status.value, bad)
        }
        assertEquals(400, call(HttpMethod.Put, "/v1/admin/games/$GAME/boards/b%20ad", board, ADMIN).status.value)
    }

    @Test
    fun Admin_WrongOrMissingToken_Is401_NoTokenConfigured_Is403() {
        val service = testService()
        withApi(service) {
            assertEquals(401, call(HttpMethod.Put, "/v1/admin/games/$GAME/boards/laps", board).status.value)
            assertEquals(401, status(HttpMethod.Put, "/v1/admin/games/$GAME/boards/laps", board, ADMIN + "x"))
            assertFalse(service.store.gameExists(GAME))
        }
        withApi(testService(admin = null)) {
            assertEquals(403, call(HttpMethod.Put, "/v1/admin/games/$GAME/boards/laps", board, ADMIN).status.value)
        }
        assertFalse(testService(admin = "too-short").adminEnabled)
    }

    @Test
    fun Bans_InstallAndIp_AndUnban() {
        val service = testService().also { it.store.seedGame() }
        withApi(service) {
            val (id, token) = newInstall()
            val ban = """{"installId":"$id","ip":"203.0.113.66"}"""
            assertEquals(204, status(HttpMethod.Post, "/v1/admin/bans", ban, ADMIN))
            assertEquals(403, submit(token, 5000).status.value)
            assertEquals(403, call(HttpMethod.Get, "/v1/games/$GAME/boards", ip = "203.0.113.66").status.value)
            assertEquals(setOf("203.0.113.66"), service.store.ipBans())
            call(HttpMethod.Post, "/v1/admin/bans", """{"installId":"$id","ip":"203.0.113.66","banned":false}""", ADMIN)
            assertEquals(200, submit(token, 5000).status.value)
            assertEquals(200, call(HttpMethod.Get, "/v1/games/$GAME/boards", ip = "203.0.113.66").status.value)
            val unknown = """{"installId":"${java.util.UUID.randomUUID()}"}"""
            assertEquals(404, status(HttpMethod.Post, "/v1/admin/bans", unknown, ADMIN))
            assertEquals(400, call(HttpMethod.Post, "/v1/admin/bans", "{}", ADMIN).status.value)
        }
    }
}
