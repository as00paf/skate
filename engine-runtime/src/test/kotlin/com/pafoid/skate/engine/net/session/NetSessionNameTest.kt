package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.platform.NEUTRAL_PLAYER_NAME
import com.pafoid.skate.engine.platform.NoOpPlatformServices
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NetSessionNameTest {
    private val world = SessionWorld()

    private fun unnamed() = world.platformPeer("", NoOpPlatformServices())

    private fun SessionWorld.Peer.join(options: Map<String, Any?> = emptyMap()) {
        assertTrue(session.joinAddress("192.168.1.20", options))
        this@NetSessionNameTest.world.stepUntil { session.status == NetStatus.CONNECTED }
    }

    private fun SessionWorld.Peer.names() = session.players.all.map { it.name }

    @Test
    fun NetSessionName_WithoutAChosenNameEveryoneIsNeutral() {
        val host = unnamed()
        val client = unnamed()
        assertTrue(host.session.host())
        client.join()
        assertEquals(listOf(NEUTRAL_PLAYER_NAME, NEUTRAL_PLAYER_NAME), host.names())
        assertEquals(host.names(), client.names())
    }

    @Test
    fun NetSessionName_TheNameOptionWinsWhenHostingAndJoining() {
        val host = unnamed()
        val client = unnamed()
        assertTrue(host.session.host(mapOf("name" to "Ada")))
        client.join(mapOf("name" to " Grace\n"))
        assertEquals(listOf("Ada", "Grace"), host.names())
        assertEquals(listOf("Ada", "Grace"), client.names())
    }

    @Test
    fun NetSessionName_TheDefaultNameIsReadAtEachJoin() {
        val host = unnamed()
        val client = unnamed()
        assertTrue(host.session.host())
        var chosen = "Player-7KQ2"
        client.session.defaultName = { chosen }
        assertEquals("Player-7KQ2", client.session.players.local.name)
        client.join()
        assertEquals("Player-7KQ2", host.names().last())
        client.session.leave()
        world.stepUntil { host.names().size == 1 }
        chosen = "Grace"
        client.join()
        assertEquals("Grace", host.names().last())
        client.session.leave()
        world.stepUntil { host.names().size == 1 }
        client.join(mapOf("name" to "  "))
        assertEquals("Grace", host.names().last())
    }

    @Test
    fun NetSessionName_ALongNameIsCutAndAnEmptyOneIsNeutral() {
        assertEquals("x".repeat(MAX_PLAYER_NAME), playerNameOf("x".repeat(5_000)))
        assertEquals(NEUTRAL_PLAYER_NAME, playerNameOf(" \t\n"))
    }
}
