package com.pafoid.skate.online.api

import com.pafoid.skate.online.GAME
import com.pafoid.skate.online.OnlineService
import com.pafoid.skate.online.json
import com.pafoid.skate.online.seedGame
import com.pafoid.skate.online.str
import com.pafoid.skate.online.testService
import com.pafoid.skate.online.withApi
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class InstallRoutesTest {
    private val service = testService().also { it.store.seedGame() }

    @Test
    fun Install_KnownGame_ReturnsIdAndTokenAndStoresOnlyTheHash() = withApi(service) {
        val r = call(HttpMethod.Post, "/v1/installs", """{"gameId":"$GAME","name":"  Ada   Racer "}""")
        assertEquals(201, r.status.value)
        val o = r.json()
        assertEquals("Ada Racer", o.str("name"))
        val token = o.str("token")
        assertTrue(token.length >= 43, "32 random bytes in base64")
        assertEquals(null, service.store.installByTokenHash(token), "the raw token is not a key")
        val stored = service.store.installByTokenHash(OnlineService.tokenHash(token))
        assertEquals(o.str("installId"), stored?.id.toString())
    }

    @Test
    fun Install_TwoInstalls_GetDifferentTokens() = withApi(service) {
        assertNotEquals(newInstall().second, newInstall().second)
    }

    @Test
    fun Install_UnknownGame_Is404() = withApi(service) {
        assertEquals(404, call(HttpMethod.Post, "/v1/installs", """{"gameId":"nope","name":"Ada"}""").status.value)
    }

    @Test
    fun Install_BadNames_Are422WithAReason() = withApi(service) {
        for (name in listOf("ab", "x".repeat(17), "Ada<script>", "B.a-d W0rd")) {
            val r = call(HttpMethod.Post, "/v1/installs", """{"gameId":"$GAME","name":"$name"}""")
            assertEquals(422, r.status.value, name)
            assertTrue(r.json().str("error").isNotBlank())
        }
    }

    @Test
    fun Install_MalformedOrHugeBody_Is400Or413() = withApi(service) {
        assertEquals(400, call(HttpMethod.Post, "/v1/installs", """{"gameId":""").status.value)
        assertEquals(400, call(HttpMethod.Post, "/v1/installs", """{"name":"Ada"}""").status.value)
        val huge = """{"gameId":"$GAME","name":"Ada","pad":"${"x".repeat(5000)}"}"""
        assertEquals(413, call(HttpMethod.Post, "/v1/installs", huge).status.value)
    }

    @Test
    fun Rename_WithToken_ChangesTheNameOnBoards() = withApi(service) {
        val (_, token) = newInstall("Ada")
        submit(token, 5000)
        val r = call(HttpMethod.Put, "/v1/installs/me/name", """{"name":"Grace"}""", token)
        assertEquals(200, r.status.value, r.bodyAsText())
        assertEquals("Grace", r.json().str("name"))
        val top = call(HttpMethod.Get, "/v1/games/$GAME/boards/laps/top").bodyAsText()
        assertTrue("\"Grace\"" in top, top)
    }

    @Test
    fun Rename_WithoutOrWithBadToken_Is401() = withApi(service) {
        assertEquals(401, call(HttpMethod.Put, "/v1/installs/me/name", """{"name":"Grace"}""").status.value)
        assertEquals(401, call(HttpMethod.Put, "/v1/installs/me/name", """{"name":"Grace"}""", "forged").status.value)
    }

    @Test
    fun Ip_ReturnsTheRightmostForwardedAddress() = withApi(service) {
        val r = call(HttpMethod.Get, "/v1/ip", ip = "203.0.113.9")
        assertEquals("203.0.113.9", r.json().str("yourAddress"))
    }

    @Test
    fun Healthz_IsOk() = withApi(service) {
        val r = call(HttpMethod.Get, "/healthz")
        assertEquals(200, r.status.value)
        assertEquals("ok", r.bodyAsText())
    }
}
