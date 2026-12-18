package com.pafoid.skate.online.api

import com.pafoid.skate.online.FakeClock
import com.pafoid.skate.online.GAME
import com.pafoid.skate.online.json
import com.pafoid.skate.online.seedGame
import com.pafoid.skate.online.str
import com.pafoid.skate.online.testService
import com.pafoid.skate.online.withApi
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class CodeRoutesTest {
    private val clock = FakeClock()
    private val service = testService(clock = clock).also { it.store.seedGame() }
    private val base = "/v1/games/$GAME/codes"
    private val register = """{"port":27015,"protocol":2,"lanAddresses":["192.168.1.20","fd00::20"]}"""

    @Test
    fun Register_ReturnsACodeAndThePublicAddressTheServiceSees() = withApi(service) {
        val (_, host) = newInstall("Host", ip = "203.0.113.5")
        val r = call(HttpMethod.Post, base, register, host, ip = "203.0.113.5")
        assertEquals(201, r.status.value, r.bodyAsText())
        val o = r.json()
        assertEquals(6, o.str("code").length)
        assertEquals("203.0.113.5", o.str("publicAddress"))
        assertEquals(90, o.getValue("ttlS").jsonPrimitive.int)
    }

    @Test
    fun Lookup_ReturnsTheHostAndTheJoinersAddress_CodeNormalized() = withApi(service) {
        val (_, host) = newInstall("Host")
        val code = call(HttpMethod.Post, base, register, host, ip = "203.0.113.5").json().str("code")
        val typed = code.lowercase().chunked(3).joinToString("-").replace('0', 'o').replace('1', 'l')
        val r = call(HttpMethod.Get, "$base/$typed", ip = "198.51.100.20")
        assertEquals(200, r.status.value, r.bodyAsText())
        assertEquals(
            """{"publicAddress":"203.0.113.5","port":27015,"protocol":2,"lanAddresses":["192.168.1.20","fd00::20"],""" +
                """"yourAddress":"198.51.100.20"}""",
            r.bodyAsText(),
        )
        assertEquals(404, call(HttpMethod.Get, "$base/ZZZZZZ").status.value)
        assertEquals(404, call(HttpMethod.Get, "$base/not-a-code").status.value)
        assertEquals(404, call(HttpMethod.Get, "/v1/games/other/codes/$code").status.value, "codes are per game")
    }

    @Test
    fun Code_ExpiresWithoutHeartbeat_AndHeartbeatsKeepItAlive() = withApi(service) {
        val (_, host) = newInstall("Host")
        val code = call(HttpMethod.Post, base, register, host).json().str("code")
        clock.advance(60_000)
        assertEquals(204, call(HttpMethod.Put, "$base/$code", token = host).status.value)
        clock.advance(60_000)
        assertEquals(200, call(HttpMethod.Get, "$base/$code").status.value, "alive 60 s after the heartbeat")
        clock.advance(31_000)
        assertEquals(404, call(HttpMethod.Get, "$base/$code").status.value)
        assertEquals(404, call(HttpMethod.Put, "$base/$code", token = host).status.value)
    }

    @Test
    fun Register_AfterExpiry_GivesTheSameCodeBackWhenFree() = withApi(service) {
        val (_, host) = newInstall("Host")
        val code = call(HttpMethod.Post, base, register, host).json().str("code")
        clock.advance(91_000)
        val again = """{"port":27015,"protocol":2,"lanAddresses":[],"code":"${code.lowercase()}"}"""
        assertEquals(code, call(HttpMethod.Post, base, again, host).json().str("code"))
    }

    @Test
    fun Register_AskingForAnotherHostsLiveCode_GetsANewCode() = withApi(service) {
        val (_, a) = newInstall("HostA")
        val (_, b) = newInstall("HostB")
        val codeA = call(HttpMethod.Post, base, register, a).json().str("code")
        val ask = """{"port":27016,"protocol":2,"code":"$codeA"}"""
        assertNotEquals(codeA, call(HttpMethod.Post, base, ask, b).json().str("code"))
    }

    @Test
    fun Register_Again_ReplacesTheInstallsPreviousCode() = withApi(service) {
        val (_, host) = newInstall("Host")
        val first = call(HttpMethod.Post, base, register, host).json().str("code")
        call(HttpMethod.Post, base, register, host)
        assertEquals(404, call(HttpMethod.Get, "$base/$first").status.value)
        assertEquals(1, service.codes.size())
    }

    @Test
    fun HeartbeatAndDelete_ByAnotherInstall_Are403() = withApi(service) {
        val (_, host) = newInstall("Host")
        val (_, other) = newInstall("Other")
        val code = call(HttpMethod.Post, base, register, host).json().str("code")
        assertEquals(403, call(HttpMethod.Put, "$base/$code", token = other).status.value)
        assertEquals(403, call(HttpMethod.Delete, "$base/$code", token = other).status.value)
        assertEquals(204, call(HttpMethod.Delete, "$base/$code", token = host).status.value)
        assertEquals(404, call(HttpMethod.Get, "$base/$code").status.value)
    }

    @Test
    fun Register_NeedsAnInstallAndValidFields() = withApi(service) {
        assertEquals(401, call(HttpMethod.Post, base, register).status.value)
        val (_, host) = newInstall("Host")
        assertEquals(400, call(HttpMethod.Post, base, """{"port":0,"protocol":2}""", host).status.value)
        val hostName = """{"port":27015,"protocol":2,"lanAddresses":["evil.example.com"]}"""
        assertEquals(400, status(HttpMethod.Post, base, hostName, host))
        val many = (1..9).joinToString(",") { "\"10.0.0.$it\"" }
        assertEquals(400, status(HttpMethod.Post, base, """{"port":27015,"protocol":2,"lanAddresses":[$many]}""", host))
    }
}
