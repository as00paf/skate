package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.session.NetStatus
import com.pafoid.skate.engine.net.session.NetWorld
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The host and clients of `scene.run --clients` over the in-process network, without engines. */
class NetTestHarnessTest {
    private val loaded = HashMap<Int, MutableList<String>>()

    private fun harness(clients: Int, config: NetConfig = NetConfig(), latencyMs: Long = 0L, loss: Float = 0f) =
        NetTestHarness(clients, config, latencyMs, loss) { index ->
            NetWorld(
                loadScene = { name, opened ->
                    loaded.getOrPut(index) { ArrayList() } += name
                    opened(true)
                    true
                },
            )
        }

    private fun NetTestHarness.run(steps: Int) = repeat(steps) { stepSessions(DT) }

    @Test
    fun Connect_HostAndTwoClients_EveryCheckPasses_AndEveryPeerLoadedTheScene() {
        val h = harness(2)
        assertTrue(h.connect("Race"))
        h.run(120)

        val checks = h.checks()
        assertEquals(4, checks.size, "$checks")
        assertTrue(checks.all { it.startsWith(NetTestHarness.PASS) }, "$checks")
        assertEquals(NetStatus.HOSTING, h.host.session.status)
        h.clients.forEach { assertEquals(NetStatus.CONNECTED, it.session.status, it.name) }
        assertEquals(listOf("Host", "Client 1", "Client 2"), h.peers.map { it.name })
        val names = h.host.session.players.all.map { it.name }
        assertEquals(listOf("Host", "Client 1", "Client 2"), names, "names reach the host")
        (0..2).forEach { assertEquals(listOf("Race"), loaded[it], "peer $it loaded the host's scene once") }
        assertEquals("PASS scene 'Race' loaded on every peer", checks.last())
    }

    @Test
    fun Connect_WithLatency_StillConnects_OnTheSharedClock() {
        val h = harness(1, latencyMs = 100L)
        h.connect("Race")
        h.run(5)
        assertEquals(NetStatus.JOINING, h.clients.single().session.status, "nothing arrived yet at 100 ms")
        h.run(120)
        assertTrue(h.checks().all { it.startsWith(NetTestHarness.PASS) }, "${h.checks()}")
        assertEquals(125L * 1000L / 60L, h.nowMs, "the clock moved by the steps, not by wall time")
    }

    @Test
    fun Checks_FailWithTheClientsStatus_WhenEveryDatagramIsLost() {
        val h = harness(2, loss = 1f)
        h.connect("Race")
        h.run(60)
        val checks = h.checks()
        assertTrue(checks.first().startsWith("FAIL Host hosting with 1 of 3 players"), "$checks")
        assertTrue(checks.any { it.startsWith("FAIL Client 2 joining") }, "$checks")
        assertEquals("FAIL scene 'Race' not loaded on Client 1, Client 2", checks.last())
    }

    @Test
    fun Leave_EndsEverySession() {
        val h = harness(1)
        h.connect("Race")
        h.run(60)
        h.leave()
        h.peers.forEach { assertEquals(NetStatus.OFFLINE, it.session.status, it.name) }
    }

    @Test
    fun Refuses_ClientsBeyondTheProjectsPlayers_AndBadNetworks() {
        assertThrows(IllegalArgumentException::class.java) { harness(0) }
        assertThrows(IllegalArgumentException::class.java) { harness(3, NetConfig(maxPlayers = 3)) }
        val many = NetTestHarness.MAX_CLIENTS + 1
        assertThrows(IllegalArgumentException::class.java) { harness(many, NetConfig(maxPlayers = 64)) }
        assertThrows(IllegalArgumentException::class.java) { harness(1, loss = 1.5f) }
        assertThrows(IllegalArgumentException::class.java) { harness(1, latencyMs = -1L) }
        assertEquals(2, NetTestHarness.maxClients(NetConfig(maxPlayers = 3)))
    }

    private companion object {
        const val DT = 1f / 60f
    }
}
