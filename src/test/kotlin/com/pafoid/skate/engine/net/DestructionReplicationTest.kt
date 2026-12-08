package com.pafoid.skate.engine.net

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.DestructionSystem
import com.pafoid.skate.engine.events.Collision
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.destruction.DebrisSpawner
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.physics3d.destruction.FracturePiece
import com.pafoid.skate.engine.physics3d.destruction.ShatterRequest
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** NET-15 (PHY-29 29j): the server breaks a replicated prop; every client breaks its copy and spawns its own debris. */
class DestructionReplicationTest {
    private val dt = 1f / 60f
    private val net = InMemoryNetwork()
    private val schema = ReplicationSchema(listOf(TransformReplicator, DestructibleReplicator))

    private val fracture = FractureData(
        model = "",
        pieces = listOf(-0.25f, 0.25f).mapIndexed { i, x ->
            val hull = listOf(-0.2f, 0.2f).flatMap { dx -> listOf(-0.2f, 0.2f).flatMap { dy -> listOf(-0.2f, 0.2f).map { dz -> Vector3f(x + dx, dy, dz) } } }
            FracturePiece("shard$i", i, hull, Vector3f(x, 0f, 0f), volume = 0.064f)
        },
    )

    /** One peer's world: its scene, its destruction system and the debris it spawned. */
    private inner class Peer(client: Boolean) {
        val events = EventSystem()
        val scene = Scene()
        val shattered = ArrayList<ShatterRequest>()
        val fractured = ArrayList<Fractured>()
        val destruction = DestructionSystem(
            if (client) clientDestructionEvents(events) else events,
            debris = DebrisSpawner { shattered += it; it.fracture.pieces.size },
            fractures = { fracture },
        )

        init {
            events.subscribe<Fractured> { fractured += it }
            destruction.init(scene)
            scene.start()
        }

        fun crate(): GameObject = GameObject("Crate").apply {
            addComponent(Transform(Vector3f(2f, 1f, -3f), rotation = Vector3f(0f, 90f, 0f)))
            addComponent(RenderComponent(model = `3dModel`("crate.glb", listOf(MeshPart(name = "shard0"), MeshPart(name = "shard1")))))
            addComponent(DestructibleComponent(mode = DestructionMode.SHATTER, fracture = "crate.skfracture"))
        }.also { scene.addChild(it) }
    }

    private val host = Peer(client = false)
    private val server = ReplicationServer(net.createTransport(), schema, NetConfig())
    private val hostReplication = DestructionReplicationServer(server, host.events)

    private inner class Remote(name: String) {
        val peer = Peer(client = true)
        val spawned = HashMap<Int, GameObject>()

        /** The scene's own crate, as a game's spawner finds a hand-placed prop by its key. */
        val sceneCrate = peer.crate()
        val client = ReplicationClient(net.createTransport(), schema, NetConfig(), spawner = { id, _, prefab ->
            (if (prefab == "crate") sceneCrate else null)?.also { spawned[id] = it }
        }, despawner = { it.parent?.removeChild(it); it.destroy() })
        val replication = DestructionReplicationClient(client, peer.destruction)

        init { client.connect("local", 40000, name) }
    }

    private fun step(vararg remotes: Remote) {
        net.nowMs += 16
        server.poll(net.nowMs)
        host.destruction.fixedUpdate(dt)
        server.tick()
        remotes.forEach {
            it.client.poll(net.nowMs)
            it.client.update(dt)
            it.peer.destruction.fixedUpdate(dt)
        }
    }

    private fun run(steps: Int, vararg remotes: Remote) = repeat(steps) { step(*remotes) }

    @Test
    fun TwoPeers_ServerBreak_BreaksThePropOnBoth_EachSpawningItsOwnDebris() {
        server.start(40000)
        val crate = host.crate()
        crate.getComponent<DestructibleComponent>()!!.fractureSeed = 42L
        val netId = server.spawn(crate, "crate")
        val remote = Remote("a")
        run(10, remote)
        assertEquals(ReplicationClient.State.CONNECTED, remote.client.state)
        assertTrue(remote.client.gameObject(netId) === remote.sceneCrate)

        val hitPoint = Vector3f(2.3f, 1.2f, -3.1f)
        assertTrue(host.destruction.damage(crate, 1000f, hitPoint))
        run(5, remote)

        assertTrue(crate.isDead, "the server's crate broke")
        assertEquals(1, host.shattered.size)
        assertEquals(1, remote.replication.liveBreaks)
        assertTrue(remote.sceneCrate.isDead, "the client's crate broke too")
        val local = remote.peer.shattered.single()
        assertTrue(local.prop === remote.sceneCrate, "the client spawned its own debris for its crate")
        assertTrue(local.point.distance(hitPoint) < 0.002f, "same break point within 1 mm: ${local.point}")
        val event = remote.peer.fractured.single()
        assertEquals(DestructionMode.SHATTER, event.mode)
        assertEquals(2, event.pieces)
        val destructible = remote.sceneCrate.getComponent<DestructibleComponent>()!!
        assertTrue(destructible.broken)
        assertEquals(42L, destructible.fractureSeed)
        assertNull(remote.client.gameObject(netId), "a broken prop is no longer replicated")
        assertEquals(0, remote.spawned.values.count { !it.isDead }, "the despawn after the break did not remove anything else")
    }

    @Test
    fun ClientCollisions_NeverBreakAProp_IntegrityFollowsTheServer() {
        server.start(40000)
        val crate = host.crate()
        server.spawn(crate, "crate")
        val remote = Remote("a")
        run(10, remote)

        remote.peer.events.publish(Collision(remote.sceneCrate, GameObject("Skater"), Vector3f(2f, 1f, -3f), Vector3f(1f, 0f, 0f), 10_000f))
        run(3, remote)
        assertFalse(remote.sceneCrate.isDead, "a client never breaks a prop on its own")
        assertTrue(remote.peer.shattered.isEmpty())

        assertTrue(host.destruction.damage(crate, 30f, Vector3f(2f, 1f, -3f)))
        run(10, remote)
        assertEquals(70f, remote.sceneCrate.getComponent<DestructibleComponent>()!!.integrity, 1f / 16f)
        assertFalse(remote.sceneCrate.isDead)
    }

    @Test
    fun LateJoiner_SeesTheRemains_WithoutDebris() {
        server.start(40000)
        val crate = host.crate()
        val netId = server.spawn(crate, "crate")
        val early = Remote("early")
        run(5, early)
        assertTrue(host.destruction.breakNow(crate, Vector3f(2f, 1f, -3f)))
        run(5, early)
        assertEquals(1, hostReplication.brokenCount)

        val late = Remote("late")
        run(10, early, late)

        assertEquals(ReplicationClient.State.CONNECTED, late.client.state)
        assertEquals(1, late.replication.lateRemains)
        assertEquals(0, late.replication.liveBreaks)
        assertTrue(late.sceneCrate.isDead, "the late joiner's crate is gone")
        assertTrue(late.sceneCrate.getComponent<DestructibleComponent>()!!.broken)
        assertTrue(late.peer.shattered.isEmpty(), "no debris for a break the client did not see")
        assertTrue(late.peer.fractured.isEmpty(), "no break effects either")
        assertNull(late.client.gameObject(netId))
        assertEquals(1, early.peer.shattered.size, "the replay went to the late joiner only")
    }

    @Test
    fun FracturedMessage_RoundTrips_AndKeepsThePointInThePropFrame() {
        val prop = GameObject("Prop").apply { addComponent(Transform(Vector3f(5f, 0f, 1f), scale = Vector3f(2f), rotation = Vector3f(0f, 90f, 0f))) }
        val world = Vector3f(5.5f, 1f, 0.25f)
        val mm = FracturedMessage.localPointMm(prop, world)
        val message = FracturedMessage(7, mm, 420.5f, Long.MIN_VALUE + 3)
        val late = message.copy(late = true, ownerClientId = 3, prefabId = "props/crate")

        for (m in listOf(message, late)) {
            val read = FracturedMessage.read(NetReader(m.encode()))
            assertEquals(m, read)
        }
        assertTrue(message.encode().contentEquals(message.copy().encode()), "encoding is deterministic")
        val back = FracturedMessage.worldPoint(prop, message.localPoint())
        assertTrue(back.distance(world) < 0.002f, "world → prop frame → world: $back")
    }

    @Test
    fun GameEvents_GoToOneClientOrAll_InOrderWithSpawns() {
        server.start(40000)
        val a = Remote("a")
        val b = Remote("b")
        run(5, a, b)
        val gotA = ArrayList<Int>()
        val gotB = ArrayList<Int>()
        a.client.onEvent(NetEventType.FIRST_GAME) { gotA += it.readVarInt() }
        b.client.onEvent(NetEventType.FIRST_GAME) { gotB += it.readVarInt() }

        server.sendEvent(NetEventType.FIRST_GAME, NetWriter(4).also { it.writeVarInt(1) }.toByteArray())
        server.sendEvent(NetEventType.FIRST_GAME, NetWriter(4).also { it.writeVarInt(2) }.toByteArray(), toClientId = b.client.clientId)
        run(3, a, b)

        assertEquals(listOf(1), gotA)
        assertEquals(listOf(1, 2), gotB)
    }
}
