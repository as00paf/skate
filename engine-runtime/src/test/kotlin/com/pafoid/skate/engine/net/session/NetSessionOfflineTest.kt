package com.pafoid.skate.engine.net.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NetSessionOfflineTest {
    private val world = SessionWorld()
    private val solo = world.peer("solo")
    private val net = solo.session

    @Test
    fun NetSessionOffline_ReportsOneLocalHostPlayer() {
        assertEquals(NetStatus.OFFLINE, net.status)
        assertFalse(net.isOnline)
        assertTrue(net.isHost)
        val me = net.players.all.single()
        val expected =
            NetPlayer(HOST_ID, "solo", isLocal = true, isHost = true, pingMs = 0, ready = false, data = emptyMap())
        assertEquals(expected, me)
        assertEquals(me, net.players.local)
        assertEquals(me, net.players[HOST_ID])
        assertEquals(emptyList(), net.addresses)
    }

    @Test
    fun NetSessionOffline_ReadyAndDataChangeTheLocalPlayer() {
        net.players.setReady(true)
        assertTrue(net.players.setData("team", "red"))
        assertFalse(net.players.setData("bad", Any()))
        assertEquals(true, net.players.local.ready)
        assertEquals(mapOf("team" to "red"), net.players.local.data)
        assertEquals(listOf(mapOf("id" to HOST_ID), mapOf("id" to HOST_ID)), solo.named(PLAYER_CHANGED))
    }

    @Test
    fun NetSessionOffline_SharedStateIsWritableAndRaisesEvents() {
        net.shared["phase"] = "countdown"
        net.shared["phase"] = "race"
        world.step()
        assertEquals("race", net.shared["phase"])
        assertEquals(listOf(mapOf<String, Any?>("key" to "phase")), solo.named(SHARED_CHANGED))
        net.shared["phase"] = Any()
        assertEquals("race", net.shared["phase"])
        assertTrue(solo.logs.any { "shared 'phase' refused" in it })
    }

    @Test
    fun NetSessionOffline_MessagesToSelfArriveNextStep() {
        val got = ArrayList<Pair<Int, Any?>>()
        net.messages.on("hit") { from, payload -> got += from to payload }
        assertTrue(net.messages.send("hit", mapOf("power" to 3.toShort())))
        assertTrue(net.messages.send("hit", 2, to = HOST_ID))
        assertFalse(net.messages.send("hit", to = 5))
        assertTrue(got.isEmpty())
        world.step()
        assertEquals<List<Pair<Int, Any?>>>(listOf(HOST_ID to mapOf("power" to 3), HOST_ID to 2), got)
    }

    @Test
    fun NetSessionOffline_LoadSceneLoadsAndIsReadyNextStep() {
        assertTrue(net.loadScene("Race"))
        assertEquals(listOf("Race"), solo.loaded)
        world.step()
        assertEquals(listOf(mapOf<String, Any?>("scene" to "Race", "epoch" to 1)), solo.named(SCENE_READY))
        solo.loads = false
        assertFalse(net.loadScene("Missing"))
    }

    @Test
    fun NetSessionOffline_TimeCountsFixedSteps() {
        world.step(world.config.tickRate * 2)
        assertEquals(2.0, net.time, 1e-9)
    }

    @Test
    fun NetSessionOffline_JoinMisuseIsRefused() {
        assertFalse(net.joinAddress("not an address"))
        assertFalse(net.join("ABCDEF"))
        assertFalse(net.join("??"))
        assertFalse(net.host(mapOf("visibility" to "secret")))
        assertEquals(NetStatus.OFFLINE, net.status)
        assertEquals(4, solo.logs.size)
    }
}
