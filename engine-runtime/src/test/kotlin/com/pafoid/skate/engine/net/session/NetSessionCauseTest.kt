package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.net.FakePeerHub
import com.pafoid.skate.engine.net.FakePlatform
import com.pafoid.skate.engine.net.JoinCodeFailure
import com.pafoid.skate.engine.net.JoinCodeRequest
import com.pafoid.skate.engine.net.JoinCodeResolver
import com.pafoid.skate.engine.net.JoinCodeResult
import com.pafoid.skate.engine.net.JoinMessages
import com.pafoid.skate.engine.net.NetCause
import com.pafoid.skate.engine.net.PublishedJoinCode
import com.pafoid.skate.engine.net.ResolvedJoinCode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The stable `cause` beside the text of every failure event. */
@OptIn(ExperimentalCoroutinesApi::class)
class NetSessionCauseTest {
    private val world = SessionWorld()

    private class FailingCodes(kind: JoinCodeFailure) : JoinCodeResolver {
        private val failed = JoinCodeResult.Failed(kind, "service text")

        override suspend fun publish(request: JoinCodeRequest): JoinCodeResult<PublishedJoinCode> = failed
        override suspend fun heartbeat(code: String): JoinCodeResult<Unit> = failed
        override suspend fun unpublish(code: String): JoinCodeResult<Unit> = failed
        override suspend fun resolve(code: String): JoinCodeResult<ResolvedJoinCode> = failed
    }

    private fun codes(kind: JoinCodeFailure) =
        JoinCodeService(FailingCodes(kind), TestScope(UnconfinedTestDispatcher())) { emptyList() }

    private fun SessionWorld.Peer.joinUntilDone(): SessionWorld.Peer {
        assertTrue(session.joinAddress("10.0.0.2"))
        this@NetSessionCauseTest.world.stepUntil { session.status != NetStatus.JOINING }
        return this
    }

    private fun SessionWorld.Peer.assertCause(event: String, cause: String, reason: String) {
        assertEquals(listOf(mapOf<String, Any?>("cause" to cause, "reason" to reason)), named(event))
        assertEquals(cause, session.failureCause)
        assertEquals(reason, session.failure)
    }

    @Test
    fun NetSessionCause_HostUnreachable() {
        world.peer("alice").joinUntilDone()
            .assertCause(FAILED, "hostUnreachable", JoinMessages.unreachableHost(world.config.port))
    }

    @Test
    fun NetSessionCause_TheHostsRefusalKeepsItsCause() {
        val host = world.peer("host")
        assertTrue(host.session.host(mapOf("maxPlayers" to 1)))
        world.peer("full").joinUntilDone().assertCause(FAILED, "serverFull", SERVER_FULL)
        host.session.acceptingPlayers = false
        world.peer("closed").joinUntilDone().assertCause(FAILED, "notAccepting", NOT_ACCEPTING)
    }

    @Test
    fun NetSessionCause_JoinCodeFailures() {
        val expected = mapOf(
            JoinCodeFailure.NOT_FOUND to "codeNotFound",
            JoinCodeFailure.REFUSED to "serviceRefused",
            JoinCodeFailure.RATE_LIMITED to "rateLimited",
            JoinCodeFailure.UNAVAILABLE to "serviceUnavailable",
        )
        for ((kind, cause) in expected) {
            val alice = world.peer("alice", codes(kind))
            assertTrue(alice.session.join("ZZZZZZ"))
            world.step()
            alice.assertCause(FAILED, cause, "service text")
        }
    }

    @Test
    fun NetSessionCause_AHostWithoutACodeKeepsHosting() {
        val host = world.peer("host", codes(JoinCodeFailure.UNAVAILABLE))
        assertTrue(host.session.host(mapOf("visibility" to VISIBILITY_CODE)))
        world.step()
        val event = mapOf<String, Any?>("code" to null, "cause" to "serviceUnavailable", "reason" to "service text")
        assertEquals(listOf(event), host.named(CODE))
        assertEquals(NetStatus.HOSTING, host.session.status)
        assertNull(host.session.failureCause)
    }

    @Test
    fun NetSessionCause_LobbyFailed() {
        val hub = FakePeerHub().also { it.failCreate = true }
        val host = world.platformPeer("host", FakePlatform(hub, hub.peer(100)))
        assertTrue(host.session.host())
        world.stepUntil { host.session.status == NetStatus.FAILED }
        assertEquals(listOf<Any?>("lobbyFailed"), host.named(FAILED).map { it["cause"] })
    }

    @Test
    fun NetSessionCause_HowAGameEnds() {
        val host = world.peer("host")
        assertTrue(host.session.host())
        val left = world.peer("left").joinUntilDone()
        host.session.leave()
        world.stepUntil { left.named(DISCONNECTED).isNotEmpty() }
        left.assertCause(DISCONNECTED, "hostLeft", JoinMessages.HOST_LEFT)
        left.session.leave()
        assertNull(left.session.failureCause)

        assertTrue(host.session.host())
        val slow = world.peer("slow").joinUntilDone()
        slow.loads = false
        assertTrue(host.session.loadScene("Race"))
        world.stepUntil(maxSteps = 2_000) { slow.named(DISCONNECTED).isNotEmpty() }
        slow.assertCause(DISCONNECTED, "sceneTimeout", DID_NOT_LOAD)

        val lost = world.peer("lost").joinUntilDone()
        world.net.dropFilter = { _, _, _ -> true }
        world.stepUntil(maxSteps = 2_000) { lost.named(DISCONNECTED).isNotEmpty() }
        lost.assertCause(DISCONNECTED, "connectionLost", JoinMessages.CONNECTION_LOST)
    }

    @Test
    fun NetSessionCause_TheNamesAreStable() {
        val names = listOf(
            "hostUnreachable", "codeNotFound", "versionMismatch", "serverFull", "notAccepting", "sceneTimeout",
            "refused", "serviceUnavailable", "serviceRefused", "rateLimited", "lobbyFailed", "hostLeft",
            "connectionLost",
        )
        assertEquals(names, NetCause.entries.map { it.wireName })
        assertEquals(NetCause.entries.toList(), names.map(NetCause::of))
        assertNull(NetCause.of("fromANewerHost"))
    }
}
