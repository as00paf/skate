package com.pafoid.skate.online.api

import com.pafoid.skate.online.DAY_MS
import com.pafoid.skate.online.FakeClock
import com.pafoid.skate.online.GAME
import com.pafoid.skate.online.HOUR_MS
import com.pafoid.skate.online.MINUTE_MS
import com.pafoid.skate.online.RELAXED
import com.pafoid.skate.online.limits.LimitsConfig
import com.pafoid.skate.online.limits.Rate
import com.pafoid.skate.online.seedGame
import com.pafoid.skate.online.testService
import com.pafoid.skate.online.withApi
import io.ktor.http.HttpMethod
import kotlin.test.Test
import kotlin.test.assertEquals

class LimitRoutesTest {
    private val clock = FakeClock()
    private val scores = "/v1/games/$GAME/boards/laps/scores"
    private val lookup = "/v1/games/$GAME/codes/ABCDEF"

    private fun service(limits: LimitsConfig) = testService(clock = clock, limits = limits).also { it.store.seedGame() }

    @Test
    fun Installs_FivePerHourPerIp_ThenRetryAfter() = withApi(service(RELAXED.copy(installs = Rate(5, HOUR_MS)))) {
        repeat(5) { newInstall("Racer$it", ip = "203.0.113.1") }
        val r = call(HttpMethod.Post, "/v1/installs", """{"gameId":"$GAME","name":"Racer6"}""", ip = "203.0.113.1")
        assertEquals(429, r.status.value)
        assertEquals("720", r.headers["Retry-After"], "one token every 12 minutes")
        newInstall("Other", ip = "203.0.113.2")
        clock.advance(720_000)
        newInstall("Racer6", ip = "203.0.113.1")
    }

    @Test
    fun Submits_TenPerMinutePerInstall_EvenFromManyIps() =
        withApi(service(RELAXED.copy(submitsPerInstall = Rate(10, MINUTE_MS)))) {
            val (_, token) = newInstall()
            repeat(10) { i ->
                assertEquals(200, status(HttpMethod.Post, scores, """{"score":${5000 - i}}""", token, "203.0.113.$i"))
            }
            assertEquals(429, status(HttpMethod.Post, scores, """{"score":4000}""", token, "203.0.113.99"))
        }

    @Test
    fun Submits_ThirtyPerMinutePerIp() = withApi(service(RELAXED.copy(submits = Rate(30, MINUTE_MS)))) {
        val tokens = (1..4).map { newInstall("Racer$it").second }
        repeat(30) { i -> assertEquals(200, status(HttpMethod.Post, scores, """{"score":5000}""", tokens[i % 4])) }
        assertEquals(429, status(HttpMethod.Post, scores, """{"score":5000}""", tokens[0]))
    }

    @Test
    fun Names_FiveChangesPerInstallPerDay() = withApi(service(RELAXED.copy(namesPerInstall = Rate(5, DAY_MS)))) {
        val (_, token) = newInstall()
        repeat(5) { assertEquals(200, status(HttpMethod.Put, "/v1/installs/me/name", """{"name":"Name$it"}""", token)) }
        assertEquals(429, status(HttpMethod.Put, "/v1/installs/me/name", """{"name":"Name6"}""", token))
    }

    @Test
    fun CodeLookups_SixtyPerMinutePerIp() = withApi(service(RELAXED.copy(codeLookups = Rate(60, MINUTE_MS)))) {
        repeat(60) { assertEquals(404, status(HttpMethod.Get, lookup, ip = "203.0.113.1")) }
        assertEquals(429, status(HttpMethod.Get, lookup, ip = "203.0.113.1"))
        clock.advance(1000)
        assertEquals(404, status(HttpMethod.Get, lookup, ip = "203.0.113.1"))
    }

    @Test
    fun BannedIp_IsRefusedEverywhere() {
        val service = service(RELAXED)
        service.setIpBanned("203.0.113.66", true)
        withApi(service) {
            assertEquals(403, status(HttpMethod.Get, "/v1/games/$GAME/boards", ip = "203.0.113.66"))
            val install = """{"gameId":"$GAME","name":"Ada"}"""
            assertEquals(403, status(HttpMethod.Post, "/v1/installs", install, ip = "203.0.113.66"))
            assertEquals(200, status(HttpMethod.Get, "/v1/games/$GAME/boards", ip = "203.0.113.67"))
        }
    }
}
