package com.pafoid.skate.engine.net.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SceneSyncTest {
    private val events = ArrayList<String>()
    private val link = SessionLink(log = {}, emit = { name, _ -> events += name })
    private val players = NetPlayers(link).also { p ->
        p.reset(HOST_ID, "host")
        listOf(1, 2).forEach { p.store(NetPlayer(it, "p$it", false, false, 0, false, emptyMap())) }
    }
    private val dropped = ArrayList<Int>()
    private val scenes = SceneSync(link, players, loader = { true }, timeoutMs = 1000).also { s ->
        s.drop = { id, _ -> dropped += id }
    }

    @Test
    fun SceneSync_ReadyWhenEveryPlayerLoaded() {
        scenes.load("Race", nowMs = 0)
        scenes.onLoaded(1, epoch = 1)
        scenes.step(10)
        assertTrue(SCENE_READY !in events)
        scenes.onLoaded(2, epoch = 0)
        scenes.step(20)
        assertTrue(SCENE_READY !in events)
        scenes.onLoaded(2, epoch = 1)
        scenes.step(30)
        assertEquals(1, events.count { it == SCENE_READY })
        assertTrue(dropped.isEmpty())
    }

    @Test
    fun SceneSync_TimeoutDropsWhoDidNotLoad() {
        scenes.load("Race", nowMs = 0)
        scenes.onLoaded(1, epoch = 1)
        scenes.step(999)
        assertTrue(SCENE_READY !in events)
        scenes.step(1000)
        assertEquals(listOf(2), dropped)
        assertEquals(1, events.count { it == SCENE_READY })
    }
}
