package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.testing.orFail
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class NetSessionInputTest {
    private val world = SessionWorld(NetConfig(netActions = listOf(STEER, THROW)))
    private val host = world.peer("host").also { it.input = FakeActions() }

    private fun hostAndJoin(vararg names: String): List<Pair<SessionWorld.Peer, FakeActions>> {
        assertTrue(host.session.host())
        return names.map { name ->
            val actions = FakeActions()
            world.peer(name).also { p ->
                p.input = actions
                assertTrue(p.session.joinAddress("192.168.1.20"))
                world.stepUntil { p.session.status == NetStatus.CONNECTED }
            } to actions
        }
    }

    private fun hostReader(id: Int) = assertNotNull(host.session.inputs.reader(id))

    @Test
    fun Host_ReadsEachClientsSampledActions() {
        val (alice, bob) = hostAndJoin("alice", "bob")
        alice.second.values[STEER] = -0.5f
        bob.second.values[STEER] = 0.75f
        bob.second.hold(THROW)
        world.step(5)
        assertEquals(-0.5f, hostReader(1).actionValue(STEER), 1f / 127f)
        assertFalse(hostReader(1).isActionDown(THROW))
        assertEquals(0.75f, hostReader(2).actionValue(STEER), 1f / 127f)
        assertTrue(hostReader(2).isActionDown(THROW))
        assertEquals(1f, hostReader(2).actionValue(THROW))
        assertEquals(0f, hostReader(2).actionValue("not.networked"))
        assertFalse(hostReader(2).isKeyDown(32), "remote players own no keyboard")

        bob.second.release(THROW)
        bob.second.values[STEER] = 0f
        world.step(5)
        assertFalse(hostReader(2).isActionDown(THROW))
        assertEquals(0f, hostReader(2).actionValue(STEER))
    }

    @Test
    fun Host_SeesAPressForOneStep_AlsoATapShorterThanAStep() {
        val (alice) = hostAndJoin("alice")
        world.step(3)
        val presses = ArrayList<Int>()
        alice.second.hold(THROW)
        repeat(10) { step -> world.step(); if (hostReader(1).wasActionPressed(THROW)) presses += step }
        assertEquals(1, presses.size, "one press while held")
        assertTrue(hostReader(1).isActionDown(THROW))

        alice.second.release(THROW)
        world.step(5)
        presses.clear()
        alice.second.tapped += THROW // pressed and released within one frame: never down at a fixed step
        alice.first.session.frame(0.016f)
        alice.second.tapped.clear()
        repeat(10) { step -> world.step(); if (hostReader(1).wasActionPressed(THROW)) presses += step }
        assertEquals(1, presses.size, "the tap reaches the host once")
        assertFalse(hostReader(1).isActionDown(THROW))
    }

    @Test
    fun LocalPlayerReadsItsOwnInput_ClientsCannotReadOthers() {
        val (alice) = hostAndJoin("alice")
        assertSame(host.input, host.session.inputs.reader(HOST_ID))
        assertSame(alice.second, alice.first.session.inputs.reader(1))
        assertNull(alice.first.session.inputs.reader(HOST_ID))
        assertNull(host.session.inputs.reader(7), "unknown player")
    }

    @Test
    fun PlayerWhoLeaves_HasNoInputOnTheHost() {
        val (alice) = hostAndJoin("alice")
        alice.second.hold(THROW)
        world.step(5)
        assertTrue(hostReader(1).isActionDown(THROW))
        alice.first.session.leave()
        world.stepUntil { host.session.players[1] == null }
        assertNull(host.session.inputs.reader(1))
    }

    @Test
    fun Offline_TheLocalPlayersInputIsTheLocalInput() {
        val solo = world.peer("solo").also { it.input = FakeActions() }
        assertSame(solo.input, solo.session.inputs.reader(solo.session.players.local.id))
        assertNull(world.peer("noinput").session.inputs.reader(HOST_ID))
    }

    @Test
    fun NoNetActions_ClientsSendNoInput() {
        val quiet = SessionWorld()
        val h = quiet.peer("host")
        assertTrue(h.session.host())
        val a = quiet.peer("alice").also { it.input = FakeActions().apply { hold(THROW) } }
        a.session.joinAddress("10.0.0.2")
        quiet.stepUntil { a.session.status == NetStatus.CONNECTED }
        quiet.step(5)
        assertFalse(h.session.inputs.reader(1).orFail().isActionDown(THROW))
    }

    /** A local input driven by the test: [values], held actions, and [tapped] presses for this frame. */
    private class FakeActions : InputReader {
        val values = HashMap<String, Float>()
        private val held = HashSet<String>()
        private val wasDown = HashSet<String>()
        val tapped = HashSet<String>()

        fun hold(a: String) { held += a; values[a] = 1f }
        fun release(a: String) { held -= a; values[a] = 0f }

        override fun actionValue(name: String) = values[name] ?: 0f
        override fun isActionDown(name: String) = name in held
        override fun wasActionPressed(name: String) = name in tapped || (name in held && wasDown.add(name))
        override fun isContextActive(context: InputContext) = true
        override fun isKeyDown(key: Int) = false
        override fun wasKeyPressed(key: Int) = false
        override fun isMouseButtonDown(button: Int) = false
        override fun wasMouseButtonPressed(button: Int) = false
        override fun mouseX() = 0f
        override fun mouseY() = 0f
        override fun mouseDeltaX() = 0f
        override fun mouseDeltaY() = 0f
        override fun scrollY() = 0f
        override fun isGamepadConnected(pad: Int) = false
        override fun gamepadAxis(axis: Int, pad: Int) = 0f
        override fun isGamepadButtonDown(button: Int, pad: Int) = false
        override fun wasGamepadButtonPressed(button: Int, pad: Int) = false
    }

    private companion object {
        const val STEER = "cb.steer"
        const val THROW = "cb.throw"
    }
}
