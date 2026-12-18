package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.net.online.FakeOnlineService
import com.pafoid.skate.engine.net.online.Online
import com.pafoid.skate.engine.net.online.OnlineJoinCodes
import com.pafoid.skate.engine.net.online.OnlineSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Sessions built with [OnlineJoinCodes] host and join by code over the online service, without Steam. */
@OptIn(ExperimentalCoroutinesApi::class)
class OnlineJoinCodesSessionTest {
    private val world = SessionWorld()
    private val scope = TestScope(UnconfinedTestDispatcher())
    private val service = FakeOnlineService(now = { 0L })
    private val settings = OnlineSettings(serviceUrl = "https://online.example.com", gameId = "crashbang")

    private fun codes(ip: String, token: String?): JoinCodeService = assertNotNull(
        OnlineJoinCodes.create(settings, token = { token }, http = { service.client(ip) }, scope = scope) {
            listOf("192.168.1.20")
        },
    )

    @Test
    fun OnlineJoinCodes_HostWithCodeVisibilityAndJoinByCode() {
        val host = world.peer("host", codes(HOST_IP, token = "install-token"))
        assertTrue(host.session.host(mapOf("visibility" to VISIBILITY_CODE)))
        world.step()
        val code = assertNotNull(host.session.code)
        assertTrue(service.isLive(code))
        assertEquals(listOf(mapOf<String, Any?>("code" to code)), host.named(CODE))

        // Looking a code up needs no identity.
        val alice = world.peer("alice", codes("198.51.100.7", token = null))
        assertTrue(alice.session.join(code))
        world.stepUntil { alice.session.status != NetStatus.JOINING }
        assertEquals(NetStatus.CONNECTED, alice.session.status)
        assertEquals(listOf("host", "alice"), host.session.players.all.map { it.name })

        host.session.leave()
        assertTrue(!service.isLive(code))
    }

    @Test
    fun OnlineJoinCodes_HostWithoutIdentityReportsNoCode() {
        val host = world.peer("host", codes(HOST_IP, token = null))
        host.session.host(mapOf("visibility" to VISIBILITY_CODE))
        world.step()
        assertNull(host.session.code)
        assertNull(host.named(CODE).single()["code"])
        assertTrue(service.requests.isEmpty())
    }

    @Test
    fun OnlineJoinCodes_NoServiceConfiguredGivesNoService() {
        assertNull(OnlineJoinCodes.create(OnlineSettings()))
        assertNull(OnlineJoinCodes.create(OnlineSettings(serviceUrl = "not a url", gameId = "crashbang")))
        assertNotNull(OnlineJoinCodes.create(settings))
    }

    @Test
    fun OnlineJoinCodes_NoServiceIdentityWithoutAServiceRun() = runTest {
        Online.shutdown()
        assertNull(Online.installToken())
    }

    private companion object {
        const val HOST_IP = "203.0.113.5"
    }
}
