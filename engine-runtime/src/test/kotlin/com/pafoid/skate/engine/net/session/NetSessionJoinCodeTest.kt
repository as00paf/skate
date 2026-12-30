package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.net.HostEndpoint
import com.pafoid.skate.engine.net.JoinCodeFailure
import com.pafoid.skate.engine.net.JoinCodeRequest
import com.pafoid.skate.engine.net.JoinCodeResolver
import com.pafoid.skate.engine.net.JoinCodeResult
import com.pafoid.skate.engine.net.JoinMessages
import com.pafoid.skate.engine.net.PublishedJoinCode
import com.pafoid.skate.engine.net.ResolvedJoinCode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A join code registry in memory: one code, a LAN candidate nobody answers on, then the host's real port. */
private class MemoryJoinCodes(private val protocolOverride: Int? = null) : JoinCodeResolver {
    val published = LinkedHashMap<String, JoinCodeRequest>()

    override suspend fun publish(request: JoinCodeRequest): JoinCodeResult<PublishedJoinCode> {
        published[CODE_TEXT] = request
        return JoinCodeResult.Ok(PublishedJoinCode(CODE_TEXT, PUBLIC, 90))
    }

    override suspend fun heartbeat(code: String): JoinCodeResult<Unit> = JoinCodeResult.Ok(Unit)

    override suspend fun unpublish(code: String): JoinCodeResult<Unit> {
        published.remove(code)
        return JoinCodeResult.Ok(Unit)
    }

    override suspend fun resolve(code: String): JoinCodeResult<ResolvedJoinCode> {
        val r = published[code]
            ?: return JoinCodeResult.Failed(JoinCodeFailure.NOT_FOUND, JoinMessages.codeNotFound(code))
        val candidates = listOf(HostEndpoint("192.168.1.20", DEAD_PORT), HostEndpoint(PUBLIC, r.port))
        return JoinCodeResult.Ok(ResolvedJoinCode(code, protocolOverride ?: r.protocol, r.port, candidates))
    }
}

private const val CODE_TEXT = "ABC123"
private const val PUBLIC = "203.0.113.5"
private const val DEAD_PORT = 27099

@OptIn(ExperimentalCoroutinesApi::class)
class NetSessionJoinCodeTest {
    private val world = SessionWorld()
    private val scope = TestScope(UnconfinedTestDispatcher())

    private fun service(codes: MemoryJoinCodes) = JoinCodeService(codes, scope) { listOf("192.168.1.20") }

    @Test
    fun NetSessionJoinCode_HostPublishesTheCodeAndUnpublishesOnLeave() {
        val codes = MemoryJoinCodes()
        val host = world.peer("host", service(codes))
        assertTrue(host.session.host(mapOf("visibility" to VISIBILITY_CODE)))
        world.step()
        assertEquals(CODE_TEXT, host.session.code)
        assertEquals(listOf(mapOf<String, Any?>("code" to CODE_TEXT)), host.named(CODE))
        val request = JoinCodeRequest(world.config.port, world.config.protocolVersion, listOf("192.168.1.20"))
        assertEquals(request, codes.published[CODE_TEXT])
        assertEquals(listOf("192.168.1.20:27015", "$PUBLIC:27015"), host.session.addresses)
        host.session.leave()
        assertEquals(null, host.session.code)
        assertTrue(codes.published.isEmpty())
    }

    @Test
    fun NetSessionJoinCode_ReadsTheNetworkInterfacesOncePerHostedGame() {
        var reads = 0
        val codes = JoinCodeService(MemoryJoinCodes(), scope) { listOf("192.168.1.${++reads}") }
        val host = world.peer("host", codes)
        host.session.host(mapOf("visibility" to VISIBILITY_CODE))
        repeat(10) {
            world.step()
            assertEquals("192.168.1.1:27015", host.session.addresses.first())
        }
        assertEquals(1, reads)
        host.session.leave()
        assertEquals(emptyList(), host.session.addresses)
        host.session.host()
        assertEquals(listOf("192.168.1.2:27015"), host.session.addresses)
    }

    @Test
    fun NetSessionJoinCode_JoinTriesEachAddressUntilTheHostAnswers() {
        val codes = MemoryJoinCodes()
        val host = world.peer("host", service(codes))
        host.session.host(mapOf("visibility" to VISIBILITY_CODE))
        world.step()
        val a = world.peer("alice", service(codes))
        assertTrue(a.session.join("abc-123"))
        assertEquals(NetStatus.JOINING, a.session.status)
        world.stepUntil { a.session.status != NetStatus.JOINING }
        assertEquals(NetStatus.CONNECTED, a.session.status)
        assertEquals(listOf("host", "alice"), host.session.players.all.map { it.name })
    }

    @Test
    fun NetSessionJoinCode_UnknownCodeOrOtherProtocolFails() {
        val a = world.peer("alice", service(MemoryJoinCodes()))
        assertTrue(a.session.join("ZZZZZZ"))
        world.step()
        assertEquals(NetStatus.FAILED, a.session.status)
        assertEquals(JoinMessages.codeNotFound("ZZZZZZ"), a.session.failure)

        val old = MemoryJoinCodes(protocolOverride = 1)
        val host = world.peer("host", service(old))
        host.session.host(mapOf("visibility" to VISIBILITY_CODE))
        val b = world.peer("bob", service(old))
        world.step()
        assertTrue(b.session.join(CODE_TEXT))
        world.step()
        assertEquals(JoinMessages.protocolMismatch(1, world.config.protocolVersion), b.session.failure)
        assertEquals("versionMismatch", b.session.failureCause)
    }
}
