package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.net.FakePeerHub
import com.pafoid.skate.engine.net.FakePlatform
import com.pafoid.skate.engine.net.JoinCode
import com.pafoid.skate.engine.net.JoinMessages
import com.pafoid.skate.engine.net.LOBBY_KEY_PROTOCOL
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetTransportMode
import com.pafoid.skate.engine.platform.LobbyVisibility
import com.pafoid.skate.testing.orFail
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Steam-style lobbies on [FakePlatform]: codes, the game list and invites. No sockets, no Steam. */
class NetSessionLobbyTest {
    private val hub = FakePeerHub()
    private val world = SessionWorld()
    private var nextPeer = 100L

    private fun peer(name: String) = world.platformPeer(name, FakePlatform(hub, hub.peer(nextPeer++)))

    private fun SessionWorld.Peer.hostAndWait(options: Map<String, Any?>) {
        assertTrue(session.host(options + mapOf("name" to "host")))
        this@NetSessionLobbyTest.world.stepUntil { named(HOSTED).isNotEmpty() }
    }

    private fun lobbyData() = hub.lobbyData.values.single()

    @Test
    fun NetSessionLobby_CodeGameGetsAFreshCodeInItsLobbyData() {
        val host = peer("host")
        host.hostAndWait(mapOf("visibility" to VISIBILITY_CODE))
        val code = assertNotNull(host.session.code)
        assertEquals(code, JoinCode.normalize(code))
        assertEquals(listOf(mapOf<String, Any?>("code" to code)), host.named(CODE))
        val data = lobbyData()
        assertEquals(code, data[SessionLobbies.KEY_CODE])
        assertEquals(VISIBILITY_CODE, data[SessionLobbies.KEY_VISIBILITY])
        assertEquals("host", data[SessionLobbies.KEY_HOST_NAME])
        assertEquals(LobbyVisibility.PUBLIC, (host.platform as FakePlatform).lastCreate?.second)
        assertEquals(emptyList(), host.session.addresses)
    }

    @Test
    fun NetSessionLobby_JoinByCodeFindsTheLobbyAndConnectsOverPeers() {
        val host = peer("host")
        host.hostAndWait(mapOf("visibility" to VISIBILITY_CODE))
        val alice = peer("alice")
        val typed = host.session.code.orFail().lowercase().chunked(3).joinToString("-")
        assertTrue(alice.session.join(typed, mapOf("name" to "alice")))
        assertEquals(NetStatus.JOINING, alice.session.status)
        world.stepUntil { alice.session.status != NetStatus.JOINING }
        assertEquals(NetStatus.CONNECTED, alice.session.status)
        world.stepUntil { host.session.players.all.size == 2 }
        assertEquals(listOf("host", "alice"), host.session.players.all.map { it.name })
    }

    @Test
    fun NetSessionLobby_UnknownCodeOrOtherVersionFails() {
        val alice = peer("alice")
        assertTrue(alice.session.join("ZZZZZZ"))
        world.step(3)
        assertEquals(NetStatus.FAILED, alice.session.status)
        assertEquals(JoinMessages.codeNotFound("ZZZZZZ"), alice.session.failure)
        assertEquals("codeNotFound", alice.session.failureCause)

        val host = peer("host")
        host.hostAndWait(mapOf("visibility" to VISIBILITY_CODE))
        lobbyData()[LOBBY_KEY_PROTOCOL] = "1"
        val bob = peer("bob")
        assertTrue(bob.session.join(host.session.code.orFail()))
        world.step(3)
        assertEquals(JoinMessages.protocolMismatch(1, world.config.protocolVersion), bob.session.failure)
        assertEquals("versionMismatch", bob.session.failureCause)
    }

    @Test
    fun NetSessionLobby_AfterTheHostLeavesItsCodeIsGone() {
        val host = peer("host")
        host.hostAndWait(mapOf("visibility" to VISIBILITY_CODE))
        val code = host.session.code.orFail()
        host.session.leave()
        assertEquals(null, host.session.code)
        val alice = peer("alice")
        alice.session.join(code)
        world.step(3)
        assertEquals(JoinMessages.codeNotFound(code), alice.session.failure)
    }

    @Test
    fun NetSessionLobby_FindListsOnlyPublicGamesOfThisVersionByTag() {
        val race = peer("race")
        race.hostAndWait(mapOf("visibility" to VISIBILITY_PUBLIC, "tags" to mapOf("mode" to "race"), "maxPlayers" to 4))
        peer("coded").hostAndWait(mapOf("visibility" to VISIBILITY_CODE, "tags" to mapOf("mode" to "race")))
        peer("trick").hostAndWait(mapOf("visibility" to VISIBILITY_PUBLIC, "tags" to mapOf("mode" to "trick")))
        peer("friends").hostAndWait(mapOf("visibility" to VISIBILITY_FRIENDS, "tags" to mapOf("mode" to "race")))
        peer("old").hostAndWait(mapOf("visibility" to VISIBILITY_PUBLIC, "tags" to mapOf("mode" to "race")))
        hub.lobbyData.maxBy { it.key }.value[LOBBY_KEY_PROTOCOL] = "1"

        val seeker = peer("seeker")
        var games: List<NetGameInfo>? = null
        seeker.session.games.find(mapOf("mode" to "race")) { games = it }
        world.step()
        val game = assertNotNull(games).single()
        assertEquals(NetGameInfo(game.id, "host", 1, 0, mapOf("mode" to "race")), game)

        var all: List<NetGameInfo>? = null
        seeker.session.games.find { all = it }
        world.step()
        assertEquals(2, all?.size)

        assertTrue(seeker.session.games.join(game, mapOf("name" to "seeker")))
        world.stepUntil { seeker.session.status != NetStatus.JOINING }
        assertEquals(NetStatus.CONNECTED, seeker.session.status)
    }

    @Test
    fun NetSessionLobby_WithoutPlatformLobbiesThereAreNoGamesAndNoLobbyJoins() {
        val direct = world.peer("direct")
        var games: List<NetGameInfo>? = null
        direct.session.games.find { games = it }
        assertEquals(emptyList(), games)
        assertFalse(direct.session.games.joinLobby(9000L))
        assertFalse(direct.session.join("ABC123"))

        val forced = SessionWorld(NetConfig(transport = NetTransportMode.DIRECT))
        val p = forced.platformPeer("p", FakePlatform(hub, hub.peer(999L)))
        p.session.games.find { games = it }
        assertEquals(emptyList(), games)
    }

    @Test
    fun NetSessionLobby_AcceptedInviteJoinsWhenOfflineAndOnlyReportsWhenBusy() {
        val host = peer("host")
        host.hostAndWait(mapOf("visibility" to VISIBILITY_FRIENDS))
        val lobbyId = hub.lobbyData.keys.single()
        assertTrue(host.session.games.invite())
        assertEquals(listOf(lobbyId), (host.platform as FakePlatform).inviteDialogs)

        val alice = peer("alice")
        assertFalse(alice.session.games.invite())
        (alice.platform as FakePlatform).acceptInvite(lobbyId)
        world.stepUntil { alice.session.status == NetStatus.CONNECTED }
        assertEquals(listOf(mapOf<String, Any?>("id" to lobbyId, "joined" to true)), alice.named(INVITE_ACCEPTED))

        (alice.platform as FakePlatform).acceptInvite(lobbyId)
        world.step(2)
        assertEquals(mapOf<String, Any?>("id" to lobbyId, "joined" to false), alice.named(INVITE_ACCEPTED).last())
        assertEquals(NetStatus.CONNECTED, alice.session.status)
    }
}
