package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.net.InMemoryNetwork
import com.pafoid.skate.engine.net.NetAuthority
import com.pafoid.skate.engine.net.NetBodies
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetState
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.engine.platform.NoOpPlatformServices
import com.pafoid.skate.engine.platform.PlatformServices
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f

/** Sessions over one [InMemoryNetwork] stepped together on a fake 60 Hz clock; no sockets. */
internal class SessionWorld(val config: NetConfig = NetConfig()) {
    val net = InMemoryNetwork()
    val sessions = ArrayList<Peer>()

    /** [platform] defaults to no platform: direct UDP over [net]. */
    inner class Peer(
        name: String,
        joinCodes: JoinCodeService?,
        val platform: PlatformServices = NoOpPlatformServices(name),
    ) {
        val events = ArrayList<Pair<String, Map<String, Any?>>>()
        val loaded = ArrayList<String>()
        val logs = ArrayList<String>()
        var loads = true
        var input: InputReader? = null
        val world = FakeWorld()
        val session = NetSession(
            platform,
            NetWorld(::load, world.entities, world.bodies) { input },
            config = { config },
            joinCodes = joinCodes,
            transports = NetTransports(direct = { net.createTransport() }),
            log = { logs += it },
        )

        private fun load(scene: String, opened: (Boolean) -> Unit): Boolean {
            loaded += scene
            if (loads) {
                world.load(scene)
                opened(true)
            }
            return loads
        }

        init { session.addListener { n, d -> events += n to d } }

        fun named(event: String) = events.filter { it.first == event }.map { it.second }
    }

    fun peer(name: String, joinCodes: JoinCodeService? = null) = Peer(name, joinCodes).also { sessions += it }

    /** A peer whose platform has lobbies and peer networking (a fake Steam). */
    fun platformPeer(name: String, platform: PlatformServices, joinCodes: JoinCodeService? = null) =
        Peer(name, joinCodes, platform).also { sessions += it }

    fun step(n: Int = 1) = repeat(n) {
        net.nowMs += STEP_MS
        sessions.forEach {
            it.platform.update()
            it.session.fixedStep(net.nowMs)
            it.session.frame(STEP_MS / 1000f)
        }
    }

    fun stepUntil(maxSteps: Int = 600, done: () -> Boolean) {
        var n = 0
        while (!done()) {
            check(n++ < maxSteps) { "condition not met after $maxSteps steps" }
            step()
        }
    }
}

internal const val STEP_MS = 16L

/**
 * A peer's game world without an engine: prefab ids starting with "car" spawn owner-authority objects, others
 * server-authority ones; the scene "level" holds a gate (server authority) and a parked car (owner authority) with
 * fixed guids. Bodies record whether they are simulated, where they were placed and their velocities.
 */
internal class FakeWorld {
    val spawned = ArrayList<GameObject>()
    var scene: List<GameObject> = emptyList()

    /** False: a load of the scene that is open keeps its objects, as between the editor's open scenes. */
    var rebuildsOpenScene = true
    private var open: String? = null
    val simulated = HashMap<GameObject, Boolean>()
    val placed = HashMap<GameObject, Int>()
    val linear = HashMap<GameObject, Vector3f>()
    val angular = HashMap<GameObject, Vector3f>()

    val entities = object : NetEntities {
        override fun spawn(prefabId: String): GameObject = newObject(prefabId).also { spawned += it }
        override fun despawn(go: GameObject) {
            spawned -= go
            scene = scene - go
        }
        override fun sceneObjects(): List<GameObject> = scene + spawned
    }

    val bodies = object : NetBodies {
        override fun setSimulated(go: GameObject, simulated: Boolean) { this@FakeWorld.simulated[go] = simulated }
        override fun place(go: GameObject) { placed[go] = (placed[go] ?: 0) + 1 }
        override fun velocity(go: GameObject, linear: Vector3f, angular: Vector3f) {
            this@FakeWorld.linear[go]?.let(linear::set)
            this@FakeWorld.angular[go]?.let(angular::set)
        }
        override fun setVelocity(go: GameObject, linear: Vector3f, angular: Vector3f) {
            this@FakeWorld.linear[go] = Vector3f(linear)
            this@FakeWorld.angular[go] = Vector3f(angular)
        }
    }

    fun load(name: String) {
        if (open == name && !rebuildsOpenScene) return
        open = name
        spawned.clear()
        scene = emptyList()
        if (name == LEVEL) {
            scene = listOf(
                newObject("gate").also { it.guid = GATE_GUID },
                newObject("car-parked").also { it.guid = PARKED_GUID },
            )
        }
    }

    /** Moves [go] by [dx] along x and records a velocity of [speed] m/s, as its owner's physics would. */
    fun drive(go: GameObject, dx: Float, speed: Float = dx * 60f) {
        go.requireComponent<Transform>().translation.x += dx
        linear[go] = Vector3f(speed, 0f, 0f)
    }

    fun inScene(guid: String) = scene.single { it.guid == guid }

    private fun newObject(key: String) = GameObject(key).also {
        it.addComponent(Transform())
        it.addComponent(NetState())
        val authority = when {
            key.startsWith("car") -> NetAuthority.OWNER
            else -> NetAuthority.SERVER
        }
        it.addComponent(NetworkIdentity(prefabId = key, authority = authority))
    }

    companion object {
        const val LEVEL = "level"
        const val GATE_GUID = "guid-gate"
        const val PARKED_GUID = "guid-parked-car"
    }
}

internal fun GameObject.x(): Float = requireComponent<Transform>().translation.x
