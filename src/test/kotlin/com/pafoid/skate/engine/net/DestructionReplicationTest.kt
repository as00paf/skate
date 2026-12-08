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
import com.pafoid.skate.engine.physics3d.destruction.DestructionService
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
            FracturePiece("shard$i", i, hull, Vector3f(x, 0f, 0f), volume = 0.064f, anchored = i == 0)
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
            prefabs = { ref -> if (ref == "crate_broken") GameObject("Crate (broken)").also { it.addComponent(Transform()) } else null },
            debris = object : DebrisSpawner {
                override fun shatter(request: ShatterRequest): Int { shattered += request; return request.fracture.pieces.size }
            },
            fractures = { fracture },
        )

        init {
            events.subscribe<Fractured> { fractured += it }
            destruction.init(scene)
            scene.start()
        }

        fun crate(mode: DestructionMode = DestructionMode.SHATTER): GameObject = GameObject("Crate").apply {
            addComponent(Transform(Vector3f(2f, 1f, -3f), rotation = Vector3f(0f, 90f, 0f)))
            addComponent(RenderComponent(model = `3dModel`("crate.glb", listOf(MeshPart(name = "shard0"), MeshPart(name = "shard1")))))
            addComponent(DestructibleComponent(mode = mode, fracture = "crate.skfracture", brokenPrefab = "crate_broken"))
        }.also { scene.addChild(it) }
    }

    private val host = Peer(client = false)
    private val server = ReplicationServer(net.createTransport(), schema, NetConfig())
    private val hostReplication = DestructionReplicationServer(server, host.events)

    private inner class Remote(name: String, mode: DestructionMode = DestructionMode.SHATTER) {
        val peer = Peer(client = true)
        val spawned = HashMap<Int, GameObject>()

        /** The scene's own crate, as a game's spawner finds a hand-placed prop by its key. */
        val sceneCrate = peer.crate(mode)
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
        assertTrue(host.destruction.breakNow(crate, hitPoint, impulse = 420f))
        run(5, remote)

        assertTrue(crate.isDead || !crate.isVisible, "the server's crate broke (an anchored piece leaves a hidden marker)")
        assertEquals(1, host.shattered.size)
        assertEquals(1, remote.replication.liveBreaks)
        assertTrue(remote.sceneCrate.isDead || !remote.sceneCrate.isVisible, "the client's crate broke too")
        val local = remote.peer.shattered.single()
        assertTrue(local.prop === remote.sceneCrate, "the client spawned its own debris for its crate")
        assertTrue(local.point.distance(hitPoint) < 0.002f, "same break point within 1 mm: ${local.point}")
        val event = remote.peer.fractured.single()
        assertEquals(DestructionMode.SHATTER, event.mode)
        assertEquals(2, event.pieces)
        assertEquals(420f, event.impulse, "the client's break reports the server's impulse")
        assertTrue(remote.sceneCrate.getComponent<DestructibleComponent>()!!.broken)
        assertNull(remote.client.gameObject(netId), "a broken prop is no longer replicated")
        assertTrue(remote.sceneCrate.isDead || remote.sceneCrate.parent === remote.peer.scene, "the despawn after the break did not take the marker away")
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

    /** Breaks a networked crate before [late] joins, with [early] watching; returns its net id. */
    private fun breakBeforeJoin(mode: DestructionMode, early: Remote, late: () -> Remote): Pair<Int, Remote> {
        server.start(40000)
        val crate = host.crate(mode)
        val netId = server.spawn(crate, "crate")
        run(5, early)
        assertTrue(host.destruction.breakNow(crate, Vector3f(2f, 1f, -3f), impulse = 300f))
        run(5, early)
        assertEquals(1, hostReplication.brokenCount)
        val joiner = late()
        run(10, early, joiner)
        assertEquals(ReplicationClient.State.CONNECTED, joiner.client.state)
        assertEquals(1, joiner.replication.lateRemains)
        assertEquals(0, joiner.replication.liveBreaks)
        assertTrue(joiner.peer.fractured.isEmpty(), "no break effects for a break the client did not see")
        assertNull(joiner.client.gameObject(netId))
        return netId to joiner
    }

    @Test
    fun LateJoiner_SeesTheAnchoredRemains_NotAnEmptySpot_AndNoDebris() {
        val early = Remote("early")
        val (_, late) = breakBeforeJoin(DestructionMode.SHATTER, early) { Remote("late") }

        val remains = late.peer.shattered.single()
        assertTrue(remains.anchoredOnly, "only the anchored pieces: the remains, no debris")
        assertTrue(remains.prop === late.sceneCrate)
        assertTrue(late.sceneCrate.getComponent<DestructibleComponent>()!!.broken)
        assertFalse(late.sceneCrate.isVisible, "the intact crate is hidden behind its remains")
        assertFalse(early.peer.shattered.single().anchoredOnly, "the early client saw the full break")
        assertEquals(1, early.peer.shattered.size, "the replay went to the late joiner only")
    }

    @Test
    fun LateJoiner_SwapProp_ShowsItsBrokenPrefab() {
        val early = Remote("early", DestructionMode.SWAP)
        val (_, late) = breakBeforeJoin(DestructionMode.SWAP, early) { Remote("late", DestructionMode.SWAP) }

        assertTrue(late.sceneCrate.isDead, "the intact crate is replaced")
        assertTrue(late.peer.scene.children.any { it.name == "Crate (broken)" }, "its broken prefab stands in its place")
        assertTrue(late.peer.shattered.isEmpty())
    }

    /** Records what the client asks of its destruction service. */
    private class RecordingService : DestructionService {
        val breaks = ArrayList<List<Any?>>()
        val shown = ArrayList<List<Any?>>()
        override fun damage(target: GameObject, amount: Float, point: Vector3f, type: String) = false
        override fun breakNow(target: GameObject, point: Vector3f, impulse: Float, seed: Long?): Boolean {
            breaks += listOf(target, Vector3f(point), impulse, seed); return true
        }
        override fun showBroken(target: GameObject, seed: Long?, localPoint: Vector3f?): Boolean {
            shown += listOf(target, seed, localPoint?.let(::Vector3f)); return true
        }
        override fun explode(position: Vector3f, radius: Float, damage: Float, impulse: Float, type: String, layerMask: Int) = emptyList<GameObject>()
    }

    @Test
    fun Client_PassesTheServersImpulseSeedAndPoint_ToBreakNowAndShowBroken() {
        server.start(40000)
        val prop = GameObject("Prop").apply { addComponent(Transform(Vector3f(1f, 0f, 0f))) }
        val ghost = GameObject("Ghost").apply { addComponent(Transform(Vector3f(1f, 0f, 0f))) }
        val service = RecordingService()
        val client = ReplicationClient(net.createTransport(), schema, NetConfig(), spawner = { _, _, key -> if (key == "prop") prop else ghost })
        DestructionReplicationClient(client, service)
        client.connect("local", 40000, "a")
        val netId = server.spawn(GameObject("Prop").apply { addComponent(Transform(Vector3f(1f, 0f, 0f))) }, "prop")
        repeat(5) { net.nowMs += 16; server.poll(net.nowMs); server.tick(); client.poll(net.nowMs) }

        val live = FracturedMessage(netId, intArrayOf(250, -100, 0), 380f, seed = 0x1234_5678_9AL)
        server.sendEvent(NetEventType.FRACTURED, live.encode())
        val replay = FracturedMessage(99, intArrayOf(0, 500, 0), 10f, seed = 77L, late = true, prefabId = "ghost")
        server.sendEvent(NetEventType.FRACTURED, replay.encode())
        repeat(3) { net.nowMs += 16; server.poll(net.nowMs); server.tick(); client.poll(net.nowMs) }

        val (target, point, impulse, seed) = service.breaks.single()
        assertTrue(target === prop)
        assertTrue((point as Vector3f).distance(Vector3f(1.25f, -0.1f, 0f)) < 1e-4f, "world point: $point")
        assertEquals(380f, impulse)
        assertEquals(0x1234_5678_9AL, seed)
        val (shownTarget, shownSeed, shownPoint) = service.shown.single()
        assertTrue(shownTarget === ghost)
        assertEquals(77L, shownSeed)
        assertEquals(Vector3f(0f, 0.5f, 0f), shownPoint, "the prop-local cut point, as the server sent it")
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
