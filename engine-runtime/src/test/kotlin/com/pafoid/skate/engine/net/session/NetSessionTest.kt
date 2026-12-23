package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.net.JoinMessages
import com.pafoid.skate.testing.orFail
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NetSessionTest {
    private val world = SessionWorld()
    private val host = world.peer("host")

    private fun hostAndJoin(vararg names: String): List<SessionWorld.Peer> {
        assertTrue(host.session.host())
        return names.map { name ->
            world.peer(name).also { p ->
                assertTrue(p.session.joinAddress("192.168.1.20"))
                world.stepUntil { p.session.status == NetStatus.CONNECTED }
            }
        }
    }

    @Test
    fun NetSession_JoinAddressUsesTheDefaultPortAndEveryoneSeesThePlayers() {
        val (a, b) = hostAndJoin("alice", "bob")
        assertEquals(NetStatus.HOSTING, host.session.status)
        assertEquals(1, host.named(HOSTED).size)
        assertEquals(1, a.named(CONNECTED).size)
        for (p in listOf(host, a, b)) {
            assertTrue(p.session.isOnline)
            assertEquals(listOf("host" to 0, "alice" to 1, "bob" to 2), p.session.players.all.map { it.name to it.id })
            assertEquals(listOf(true, false, false), p.session.players.all.map { it.isHost })
        }
        assertTrue(host.session.isHost)
        assertFalse(a.session.isHost)
        assertEquals(1, a.session.players.local.id)
        assertTrue(a.session.players.local.isLocal)
        assertFalse(a.session.players[HOST_ID].orFail().isLocal)
        assertEquals(listOf(1, 2), host.named(PLAYER_JOINED).map { it["id"] })
        assertEquals(listOf(2), a.named(PLAYER_JOINED).map { it["id"] })
    }

    @Test
    fun NetSession_UnreachableHostFailsWithThePortToForward() {
        val a = world.peer("alice")
        assertTrue(a.session.joinAddress("203.0.113.5:27016"))
        assertEquals(NetStatus.JOINING, a.session.status)
        assertFalse(a.session.isOnline)
        world.stepUntil { a.session.status == NetStatus.FAILED }
        assertEquals(JoinMessages.unreachableHost(27016), a.session.failure)
        assertEquals(listOf(JoinMessages.unreachableHost(27016)), a.named(FAILED).map { it["reason"] })
        assertEquals(1, a.session.players.all.size)
        assertTrue(a.session.isHost)
    }

    @Test
    fun NetSession_ReadyAndPlayerDataReachEveryone() {
        val (a, b) = hostAndJoin("alice", "bob")
        a.session.players.setReady(true)
        a.session.players.setData("team", "red")
        host.session.players.setData("mountain", "bluebird")
        world.step(10)
        for (p in listOf(host, a, b)) {
            val alice = p.session.players[1].orFail()
            assertTrue(alice.ready)
            assertEquals(mapOf("team" to "red"), alice.data)
            assertEquals(mapOf("mountain" to "bluebird"), p.session.players[HOST_ID].orFail().data)
        }
        assertTrue(b.named(PLAYER_CHANGED).any { it["id"] == 1 })
    }

    @Test
    fun NetSession_WhatAClientSetWhileJoiningReachesTheHost() {
        assertTrue(host.session.host())
        val a = world.peer("alice")
        a.session.joinAddress("10.0.0.2")
        a.session.players.setData("car", "gt")
        a.session.players.setReady(true)
        world.stepUntil { host.session.players[1]?.ready == true }
        assertEquals(mapOf("car" to "gt"), host.session.players[1].orFail().data)
    }

    @Test
    fun NetSession_SharedStateIsHostWrittenAndReachesLateJoiners() {
        val (a) = hostAndJoin("alice")
        host.session.shared["phase"] = "countdown"
        host.session.shared["start"] = 12.5
        a.session.shared["phase"] = "hacked"
        world.step(10)
        assertEquals(mapOf("phase" to "countdown", "start" to 12.5), a.session.shared.toMap())
        assertTrue(a.logs.any { "only the host" in it })
        assertEquals(listOf("phase", "start"), a.named(SHARED_CHANGED).map { it["key"] })

        host.session.shared.remove("start")
        val late = world.peer("late")
        late.session.joinAddress("10.0.0.2")
        world.stepUntil { late.session.status == NetStatus.CONNECTED }
        world.step(5)
        assertEquals(mapOf("phase" to "countdown"), a.session.shared.toMap())
        assertEquals(mapOf("phase" to "countdown"), late.session.shared.toMap())
    }

    @Test
    fun NetSession_MessagesGoToTheHostOrFromTheHostToOneOrAll() {
        val (a, b) = hostAndJoin("alice", "bob")
        val got = HashMap<String, MutableList<Pair<Int, Any?>>>()
        for (p in listOf(host, a, b)) {
            p.session.messages.on("m") { from, payload ->
                got.getOrPut(p.session.players.local.name) { ArrayList() } += from to payload
            }
        }
        assertTrue(a.session.messages.send("m", "throw"))
        assertFalse(a.session.messages.send("m", "direct", to = 2))
        world.step(5)
        assertEquals(mapOf("host" to listOf<Pair<Int, Any?>>(1 to "throw")), got)

        got.clear()
        assertTrue(host.session.messages.send("m", listOf(1, 2), to = 2))
        assertTrue(host.session.messages.send("m", "all"))
        world.step(5)
        assertEquals<List<Pair<Int, Any?>>?>(listOf(0 to listOf(1, 2), 0 to "all"), got["bob"])
        assertEquals<List<Pair<Int, Any?>>?>(listOf(0 to "all"), got["alice"])
        assertEquals<List<Pair<Int, Any?>>?>(listOf(0 to "all"), got["host"])
    }

    @Test
    fun NetSession_LoadSceneLoadsEverywhereThenSceneReady() {
        val (a, b) = hostAndJoin("alice", "bob")
        assertFalse(a.session.loadScene("Race"))
        assertTrue(host.session.loadScene("Race"))
        assertTrue(host.named(SCENE_READY).isEmpty())
        world.stepUntil { host.named(SCENE_READY).isNotEmpty() }
        assertEquals(listOf("Race"), a.loaded)
        assertEquals(listOf("Race"), b.loaded)
        assertEquals(mapOf<String, Any?>("scene" to "Race", "epoch" to 1), host.named(SCENE_READY).single())

        val late = world.peer("late")
        late.session.joinAddress("10.0.0.2")
        world.stepUntil { late.session.status == NetStatus.CONNECTED }
        world.step(5)
        assertEquals(listOf("Race"), late.loaded)
    }

    @Test
    fun NetSession_PlayersWhoDoNotLoadInTimeAreDropped() {
        val (a, b) = hostAndJoin("alice", "bob")
        b.loads = false
        host.session.loadScene("Race")
        world.step((SCENE_READY_TIMEOUT_MS / STEP_MS).toInt() - 10)
        assertTrue(host.named(SCENE_READY).isEmpty())
        world.step(20)
        assertEquals(1, host.named(SCENE_READY).size)
        assertEquals(listOf("host", "alice"), host.session.players.all.map { it.name })
        assertEquals(listOf(mapOf<String, Any?>("id" to 2, "reason" to DID_NOT_LOAD)), host.named(PLAYER_LEFT))
        world.step(5)
        assertEquals(listOf("host", "alice"), a.session.players.all.map { it.name })
        assertEquals(listOf(DID_NOT_LOAD), b.named(DISCONNECTED).map { it["reason"] })
    }

    @Test
    fun NetSession_NotAcceptingPlayersOrFullRefusesJoins() {
        assertTrue(host.session.host(mapOf("maxPlayers" to 2)))
        host.session.acceptingPlayers = false
        val a = world.peer("alice")
        a.session.joinAddress("10.0.0.2")
        world.stepUntil { a.session.status == NetStatus.FAILED }
        assertEquals(NOT_ACCEPTING, a.session.failure)

        host.session.acceptingPlayers = true
        a.session.joinAddress("10.0.0.2")
        world.stepUntil { a.session.status == NetStatus.CONNECTED }
        val b = world.peer("bob")
        b.session.joinAddress("10.0.0.2")
        world.stepUntil { b.session.status == NetStatus.FAILED }
        assertEquals("server full", b.session.failure)
    }

    @Test
    fun NetSession_HostLeavingEndsTheSessionForEveryone() {
        val (a) = hostAndJoin("alice")
        host.session.shared["phase"] = "race"
        world.step(5)
        host.session.leave()
        assertEquals(NetStatus.OFFLINE, host.session.status)
        world.stepUntil { a.session.status == NetStatus.OFFLINE }
        assertEquals(JoinMessages.HOST_LEFT, a.session.failure)
        assertEquals(listOf(JoinMessages.HOST_LEFT), a.named(DISCONNECTED).map { it["reason"] })
        assertEquals(listOf("alice" to HOST_ID), a.session.players.all.map { it.name to it.id })
        assertTrue(a.session.isHost)
        assertTrue(a.session.shared.isEmpty())
    }

    @Test
    fun NetSession_ClientLeavingIsAPlayerLeft() {
        val (a, b) = hostAndJoin("alice", "bob")
        a.session.leave()
        assertNull(a.session.failure)
        world.stepUntil { host.session.players.all.size == 2 }
        world.step(5)
        assertEquals(listOf(1), host.named(PLAYER_LEFT).map { it["id"] })
        assertEquals(listOf("host", "bob"), b.session.players.all.map { it.name })
    }

    @Test
    fun NetSession_SecondHostOrJoinNeedsLeaveFirst() {
        assertTrue(host.session.host())
        assertFalse(host.session.host())
        assertFalse(host.session.joinAddress("10.0.0.2"))
        host.session.leave()
        assertTrue(host.session.host())
    }

    @Test
    fun NetSession_MatchClockIsTheHostTick() {
        val (a) = hostAndJoin("alice")
        world.step(120)
        assertEquals(host.session.time, a.session.time, 0.1)
        assertTrue(host.session.time > 1.0)
    }
}
