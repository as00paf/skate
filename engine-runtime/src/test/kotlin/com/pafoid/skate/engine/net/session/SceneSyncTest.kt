package com.pafoid.skate.engine.net.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SceneSyncTest {
    private val events = ArrayList<String>()
    private val logs = ArrayList<String>()
    private val link = SessionLink(log = { logs += it }, emit = { name, _ -> events += name })
    private val players = NetPlayers(link).also { p ->
        p.reset(HOST_ID, "host")
        listOf(1, 2).forEach { p.store(NetPlayer(it, "p$it", false, false, 0, false, emptyMap())) }
    }
    private val dropped = ArrayList<Int>()
    private val scenes = SceneSync(
        link, players, loader = { _, opened -> opened(true); true }, timeoutMs = 1000,
    ).also { s ->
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

    private val answers = LinkedHashMap<String, (Boolean) -> Unit>()
    private var opened = 0
    private val later = SceneSync(
        link, NetPlayers(link).also { it.reset(HOST_ID, "host") },
        loader = { name, done -> (name != MISSING).also { if (it) answers[name] = done } },
    ).also { s -> s.loaded = { opened++ } }

    private fun answer(name: String, ok: Boolean) = answers.getValue(name)(ok)

    @Test
    fun LoadOpenedLater_IsReadyOnlyOnceTheSceneIsOpen() {
        assertTrue(later.load("Race", nowMs = 0))
        later.step(10)
        assertTrue(later.loading)
        assertEquals(0, opened)
        assertTrue(SCENE_READY !in events)

        answer("Race", ok = true)
        later.step(20)
        assertFalse(later.loading)
        assertEquals(1, opened)
        assertEquals(1, events.count { it == SCENE_READY })
    }

    @Test
    fun LoadOpenedLater_ThatFails_IsLoggedAndNeverReady() {
        later.load("Race", nowMs = 0)
        answer("Race", ok = false)
        later.step(10)
        assertFalse(later.loading)
        assertEquals(0, opened)
        assertTrue(SCENE_READY !in events)
        assertEquals(listOf("scene 'Race' did not load"), logs)
    }

    @Test
    fun LoadOpenedLater_OnlyTheNewestCounts_AndARefusedOneChangesNothing() {
        later.load("Race", nowMs = 0)
        later.load("Lobby", nowMs = 0)
        assertFalse(later.load(MISSING, nowMs = 0))
        answer("Race", ok = false)
        assertTrue(later.loading)
        answer("Lobby", ok = true)
        assertFalse(later.loading)
        assertEquals(1, opened)
        assertEquals(listOf("loadScene refused: scene '$MISSING' did not load"), logs)
    }

    @Test
    fun LoadOpenedLater_AfterTheSessionEnded_IsIgnored() {
        later.load("Race", nowMs = 0)
        later.reset()
        answer("Race", ok = true)
        later.step(10)
        assertEquals(0, opened)
        assertTrue(SCENE_READY !in events)
    }

    private companion object {
        const val MISSING = "Missing"
    }
}
