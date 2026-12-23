package com.pafoid.skate.engine.net.online

import com.pafoid.skate.engine.net.HostEndpoint
import com.pafoid.skate.engine.net.JoinCodeFailure
import com.pafoid.skate.engine.net.JoinCodeRequest
import com.pafoid.skate.engine.net.JoinCodeResult
import com.pafoid.skate.engine.net.JoinOutcome
import com.pafoid.skate.engine.net.ResolvedJoinCode
import com.pafoid.skate.engine.net.joinByCode
import com.pafoid.skate.testing.orFail
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServiceJoinCodeResolverTest {
    private var clock = 0L
    private val service = FakeOnlineService(now = { clock })
    private val hostIp = "203.0.113.5"
    private val host = ServiceJoinCodeResolver(service.client(hostIp), "crashbang") { "host-token" }
    private val lan = listOf("192.168.1.20", "fd00::20")
    private val request = JoinCodeRequest(port = 27_015, protocol = 2, lanAddresses = lan)
    private val lanFirst = listOf("192.168.1.20:27015", "[fd00::20]:27015", "203.0.113.5:27015")

    private fun joiner(ip: String) = ServiceJoinCodeResolver(service.client(ip), "crashbang")

    private suspend fun publish(): String = (host.publish(request) as JoinCodeResult.Ok).value.code

    @Test
    fun `publish returns the code and the public address the service saw`() = runTest {
        val r = host.publish(request)
        assertEquals(JoinCodeResult.Ok(com.pafoid.skate.engine.net.PublishedJoinCode("7KQ2MX", hostIp, 90)), r)
        val sent = service.requests.single()
        assertEquals("POST", sent.method)
        assertEquals("/games/crashbang/codes", sent.path)
        assertEquals("host-token", sent.bearer)
    }

    @Test
    fun `a joiner on another network gets only the public address`() = runTest {
        val code = publish()
        val r = joiner("198.51.100.7").resolve(code)
        assertEquals(JoinCodeResult.Ok(ResolvedJoinCode(code, 2, 27_015, listOf(HostEndpoint(hostIp, 27_015)))), r)
        assertNull(service.requests.last().bearer)
    }

    @Test
    fun `a joiner behind the host's router tries the LAN addresses first`() = runTest {
        val code = publish()
        val r = joiner(hostIp).resolve(code) as JoinCodeResult.Ok
        assertEquals(lanFirst, r.value.candidates.map { it.toString() })
    }

    @Test
    fun `an unknown code is not found and names the code`() = runTest {
        val r = joiner("198.51.100.7").resolve("ZZZZZZ") as JoinCodeResult.Failed
        assertEquals(JoinCodeFailure.NOT_FOUND, r.kind)
        assertTrue("ZZZZZZ" in r.reason, r.reason)
    }

    @Test
    fun `a code expires 90 s after its last heartbeat`() = runTest {
        val code = publish()
        clock = 60_000
        assertEquals(JoinCodeResult.Ok(Unit), host.heartbeat(code))
        clock = 149_000
        assertIs<JoinCodeResult.Ok<*>>(joiner("198.51.100.7").resolve(code))
        clock = 150_000
        assertEquals(JoinCodeFailure.NOT_FOUND, (joiner("198.51.100.7").resolve(code) as JoinCodeResult.Failed).kind)
        assertEquals(JoinCodeFailure.NOT_FOUND, (host.heartbeat(code) as JoinCodeResult.Failed).kind)
    }

    @Test
    fun `unpublish removes the code`() = runTest {
        val code = publish()
        assertEquals(JoinCodeResult.Ok(Unit), host.unpublish(code))
        assertEquals(JoinCodeFailure.NOT_FOUND, (joiner(hostIp).resolve(code) as JoinCodeResult.Failed).kind)
    }

    @Test
    fun `only the install that registered a code can beat or delete it`() = runTest {
        val code = publish()
        val other = ServiceJoinCodeResolver(service.client("198.51.100.7"), "crashbang") { "other-token" }
        assertEquals(JoinCodeFailure.REFUSED, (other.heartbeat(code) as JoinCodeResult.Failed).kind)
        assertEquals(JoinCodeFailure.REFUSED, (other.unpublish(code) as JoinCodeResult.Failed).kind)
        assertTrue(service.isLive(code))
    }

    @Test
    fun `hosting without an online identity fails before any request`() = runTest {
        val r = joiner(hostIp).publish(request) as JoinCodeResult.Failed
        assertEquals(JoinCodeFailure.UNAVAILABLE, r.kind)
        assertTrue(service.requests.isEmpty())
    }

    private class Tokens(var current: String, private val next: String?) : InstallTokens {
        val refused = mutableListOf<String>()

        override suspend fun token() = current

        override suspend fun renew(refused: String): String? {
            this.refused += refused
            next?.let { current = it }
            return next
        }
    }

    private fun hosting(tokens: InstallTokens) = ServiceJoinCodeResolver(service.client(hostIp), "crashbang", tokens)

    @Test
    fun `a token the service does not know is renewed and the code published`() = runTest {
        service.unknownTokens += "old"
        val tokens = Tokens("old", "new")
        val resolver = hosting(tokens)
        val code = (resolver.publish(request) as JoinCodeResult.Ok).value.code
        assertEquals(listOf("old"), tokens.refused)
        assertEquals(listOf<String?>("old", "new"), service.requests.map { it.bearer })
        assertEquals(JoinCodeResult.Ok(Unit), resolver.heartbeat(code))
        assertEquals(1, tokens.refused.size)
    }

    @Test
    fun `a refused token without a replacement is refused`() = runTest {
        service.unknownTokens += listOf("old", "new")
        assertEquals(JoinCodeFailure.REFUSED,
            (hosting(Tokens("old", null)).publish(request) as JoinCodeResult.Failed).kind)
        val twice = Tokens("old", "new")
        assertEquals(JoinCodeFailure.REFUSED, (hosting(twice).publish(request) as JoinCodeResult.Failed).kind)
        assertEquals(listOf("old"), twice.refused, "renewed once per request")
    }

    @Test
    fun `a temporary error or a refused code never renews the token`() = runTest {
        val tokens = Tokens("host-token", "new")
        val answers = listOf(OnlineResponse(500, "{}"), OnlineResponse(503), OnlineResponse(429, retryAfterS = 5),
            OnlineResponse(403, """{"error":"Banned."}"""), OnlineResponse(401, "<html>Sign in</html>"))
        for (answer in answers) ServiceJoinCodeResolver({ answer }, "g", tokens).publish(request)
        ServiceJoinCodeResolver({ throw java.io.IOException("timed out") }, "g", tokens).publish(request)
        assertTrue(tokens.refused.isEmpty(), tokens.refused.toString())
        val signIn = ServiceJoinCodeResolver({ answers.last() }, "g", tokens).publish(request)
        assertEquals(JoinCodeFailure.UNAVAILABLE, (signIn as JoinCodeResult.Failed).kind)
    }

    @Test
    fun `a sleeping or broken service is unavailable, not a crash`() = runTest {
        service.down = true
        val r = joiner(hostIp).resolve("7KQ2MX") as JoinCodeResult.Failed
        assertEquals(JoinCodeFailure.UNAVAILABLE, r.kind)
        assertTrue("connect timed out" in r.reason, r.reason)
        val broken = ServiceJoinCodeResolver({ OnlineResponse(200, "<html>") }, "g")
        assertEquals(JoinCodeFailure.UNAVAILABLE, (broken.resolve("7KQ2MX") as JoinCodeResult.Failed).kind)
        val error = ServiceJoinCodeResolver({ OnlineResponse(503) }, "g")
        assertEquals(JoinCodeFailure.UNAVAILABLE, (error.resolve("7KQ2MX") as JoinCodeResult.Failed).kind)
    }

    @Test
    fun `too many lookups are rate limited with the wait`() = runTest {
        val limited = FakeOnlineService(now = { clock }, lookupsPerMinute = 2)
        val j = ServiceJoinCodeResolver(limited.client("198.51.100.7"), "g")
        j.resolve("AAAAAA"); j.resolve("AAAAAA")
        clock = 15_000
        val r = j.resolve("AAAAAA") as JoinCodeResult.Failed
        assertEquals(JoinCodeFailure.RATE_LIMITED, r.kind)
        assertEquals(46, r.retryAfterS)
        assertTrue("46 s" in r.reason, r.reason)
    }

    @Test
    fun `join by code connects to the first address that answers`() = runTest {
        val code = publish()
        val tried = mutableListOf<String>()
        val r = joinByCode(joiner(hostIp), code.lowercase(), protocolVersion = 2) {
            tried += it.toString()
            it.host == hostIp
        }
        assertEquals(JoinOutcome.Connected(HostEndpoint(hostIp, 27_015)), r)
        assertEquals(lanFirst, tried)
    }

    @Test
    fun `join by code to an unreachable host names the host's port`() = runTest {
        val code = (host.publish(request.copy(port = 27_016)) as JoinCodeResult.Ok).value.code
        val r = joinByCode(joiner("198.51.100.7"), code, protocolVersion = 2) { false } as JoinOutcome.Failed
        assertEquals("Could not reach the host. The host must forward UDP port 27016 to their computer.", r.reason)
    }

    @Test
    fun `join by code refuses another protocol before connecting`() = runTest {
        val code = publish()
        var connects = 0
        val r = joinByCode(joiner(hostIp), code, protocolVersion = 3) { connects++; true } as JoinOutcome.Failed
        assertTrue("protocol 2" in r.reason && "this game 3" in r.reason, r.reason)
        assertEquals(0, connects)
    }

    @Test
    fun `join by code checks the text before asking the service`() = runTest {
        val r = joinByCode(joiner(hostIp), "hello!", protocolVersion = 2) { true } as JoinOutcome.Failed
        assertEquals(JoinCodeFailure.INVALID, r.kind)
        assertTrue(service.requests.isEmpty())
    }

    @Test
    fun `bodies match the shared golden fixtures`() = runTest {
        val json = lenient
        val register = CodeRegisterBody(27_015, 2, listOf("192.168.1.20", "fd00::20"), "7KQ2MX")
        val sent = Json.encodeToJsonElement(CodeRegisterBody.serializer(), register)
        assertEquals(Json.parseToJsonElement(fixture("codes-register-request.json")), sent)
        val registered = json.decodeFromString(CodeRegisteredBody.serializer(), fixture("codes-register-response.json"))
        assertEquals(CodeRegisteredBody("7KQ2MX", "203.0.113.5", 90), registered)
        assertEquals(CodeLookupBody("203.0.113.5", 27_015, 2, listOf("192.168.1.20", "fd00::20"), "203.0.113.5"),
            json.decodeFromString(CodeLookupBody.serializer(), fixture("codes-lookup-response.json")))
        val lookup = fixture("codes-lookup-response.json")
        val resolved = ServiceJoinCodeResolver({ OnlineResponse(200, lookup) }, "g").resolve("7KQ2MX")
        assertEquals(3, (resolved as JoinCodeResult.Ok).value.candidates.size)
    }

    @Test
    fun `the register body omits the code when none is asked for`() = runTest {
        publish()
        val body = service.requests.single().body.orFail()
        assertTrue("\"code\"" !in body, body)
    }

    private val lenient = Json { ignoreUnknownKeys = true }

    private fun fixture(name: String): String {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            val f = File(dir, "services/online/src/test/resources/api/$name")
            if (f.isFile) return f.readText()
            dir = dir.parentFile
        }
        error("fixture $name not found above ${System.getProperty("user.dir")}")
    }
}
