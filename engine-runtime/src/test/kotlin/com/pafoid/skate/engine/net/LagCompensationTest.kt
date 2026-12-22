package com.pafoid.skate.engine.net

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Quaternionf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LagCompensationTest {
    private fun newObject(name: String) = GameObject(name).also { it.addComponent(Transform()); it.addComponent(NetState()) }
    private fun x(go: GameObject) = go.requireComponent<Transform>().translation.x

    @Test
    fun StateHistory_BlendsBetweenTicksAndClampsToWindow() {
        val schema = ReplicationSchema()
        val h = StateHistory(schema, maxTicks = 4)
        for (tick in 1..6) {
            val o = newObject("o").also { it.requireComponent<Transform>().translation.x = tick.toFloat() }
            h.record(tick, mapOf(1 to schema.capture(o)))
        }
        assertEquals(3, h.oldestTick); assertEquals(6, h.newestTick)
        fun at(t: Double): Float {
            val state = requireNotNull(h.stateAt(1, t)) { "no state at $t" }
            return Quantize.toFloat(state[0], TransformReplicator.POS_SCALE)
        }
        assertEquals(4.5f, at(4.5), 1e-3f)
        assertEquals(5f, at(5.0), 1e-3f)
        assertEquals(3f, at(1.0), 1e-3f)
        assertEquals(6f, at(9.0), 1e-3f)
        assertNull(h.stateAt(2, 4.0))
    }

    @Test
    fun LagCompensation_RewindsOthersToTheClientViewAndRestoresExactly() {
        val net = InMemoryNetwork().also { it.latencyMs = 50 }
        val server = ReplicationServer(net.createTransport())
        server.start(40000)
        server.onClientJoined = { cid, _ -> server.spawn(newObject("player$cid"), "player", cid) }
        val target = newObject("target")
        server.spawn(target, "target")
        val client = ReplicationClient(net.createTransport(), spawner = { _, _, p -> newObject(p) })
        client.connect("local", 40000)

        val speed = 6f
        repeat(120) {
            net.nowMs += 16
            client.poll(net.nowMs); client.sendInput(byteArrayOf(0))
            server.poll(net.nowMs)
            server.processInputs { _, _ -> }
            target.requireComponent<Transform>().translation.x += speed / 60f
            server.tick()
            client.poll(net.nowMs); client.update(1f / 60f)
        }
        val cid = client.clientId
        val view = server.viewTickOf(cid)
        val behindTicks = server.currentTick - view
        assertTrue(behindTicks in 6.0..15.0, "behind $behindTicks ticks")

        val now = x(target)
        val own = server.ownedBy(cid).single()
        own.requireComponent<Transform>().translation.x = 42.123457f
        val seen = server.rewound(cid) { x(target) to x(own) }
        assertEquals(now - behindTicks.toFloat() * 0.1f, seen.first, 0.01f)
        assertEquals(42.123457f, seen.second)
        assertEquals(now, x(target))
    }

    @Test
    fun Rewinder_RestoresTheExactQuaternionAfterTheRewind() {
        val schema = ReplicationSchema()
        val go = newObject("o")
        val t = go.requireComponent<Transform>()
        val h = StateHistory(schema, maxTicks = 4)
        h.record(1, mapOf(1 to schema.capture(go)))
        val pitched = Quaternionf().rotationXYZ(0.3f, Math.toRadians(90.0).toFloat(), -1.1f)
        t.setOrientation(pitched)
        val before = Quaternionf(t.orientation)
        val seen = Rewinder(schema).rewound(mapOf(1 to go), h, 1.0, { _, _ -> false }) { Quaternionf(t.orientation) }
        assertTrue(seen.equals(Quaternionf(), 1e-4f), "rewound to $seen")
        assertEquals(before, Quaternionf(t.orientation))
    }

    @Test
    fun LagCompensation_ViewTickIsClampedToTheHistoryWindow() {
        val server = ReplicationServer(InMemoryNetwork().createTransport(), config = NetConfig(lagCompensationMs = 100))
        repeat(50) { server.tick() }
        assertEquals(7, server.stateHistory.maxTicks)
        assertEquals(50.0, server.viewTickOf(99))
    }
}

private inline fun <reified T : Component> GameObject.requireComponent(): T =
    requireNotNull(getComponent<T>()) { "$name has no ${T::class.simpleName}" }
