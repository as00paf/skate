package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.net.NetAuthority
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.engine.net.ReplicationClient
import com.pafoid.skate.engine.net.ReplicationServer
import com.pafoid.skate.engine.net.Transport
import com.pafoid.skate.engine.net.simulatesLocally
import org.joml.Vector3f
import org.joml.Vector3fc

/**
 * Replicated objects of a [NetSession]: the host spawns prefabs for everyone and hands ownership around; clients
 * spawn the same prefab ids. Offline, spawning is a plain prefab spawn and every object is the local player's.
 */
class NetObjects internal constructor(
    private val link: SessionLink,
    private val players: NetPlayers,
    private val world: NetWorld,
) {
    /**
     * Host: spawns [prefabId] for everyone (clients spawn the same prefab id), owned by player [owner], at [position]
     * and [rotation] (Euler degrees) when given. Offline: a plain spawn. Clients: refused, null.
     */
    fun spawn(
        prefabId: String,
        owner: Int = HOST_ID,
        position: Vector3fc? = null,
        rotation: Vector3fc? = null,
    ): GameObject? {
        val refusal = when {
            link.isClient -> "only the host spawns for everyone"
            players[owner] == null -> "no player $owner"
            else -> null
        }
        val go = if (refusal == null) world.entities.spawn(prefabId) else null
        if (go == null) {
            link.log("spawn refused: ${refusal ?: "'$prefabId' did not spawn"}")
            return null
        }
        go.getComponent<Transform>()?.let { t ->
            position?.let { t.translation.set(it) }
            rotation?.let { t.rotation.set(it) }
        }
        link.server?.spawn(go, prefabId, owner)
        return go
    }

    /** Host or offline: removes [go] for everyone. False on clients. */
    fun despawn(go: GameObject): Boolean {
        if (link.isClient) return false.also { link.log("despawn refused: only the host despawns for everyone") }
        netId(go)?.let { id -> link.server?.despawn(id) }
        world.entities.despawn(go)
        return true
    }

    /**
     * Host: gives [go] to [playerId]. With owner authority the new owner simulates it from its last pose and velocity
     * (a steal); everyone else's copy becomes a kinematic proxy. False offline, on clients and for unknown players.
     */
    fun setOwner(go: GameObject, playerId: Int): Boolean {
        val server = link.server
        val id = netId(go)
        val refusal = when {
            link.isClient || server == null -> "only the host of an online game changes owners"
            id == null -> "'${go.name}' is not replicated"
            players[playerId] == null -> "no player $playerId"
            else -> null
        }
        if (refusal != null) link.log("setOwner refused: $refusal")
        return refusal == null && server != null && id != null && server.setOwner(id, playerId)
    }

    /** The owning player's id; null when [go] is not replicated. */
    fun owner(go: GameObject): Int? = identity(go)?.ownerClientId

    /** Owned by the local player; offline always true. */
    fun isMine(go: GameObject): Boolean = (link.server == null && link.client == null) || owner(go) == localId

    internal val localId: Int get() = link.client?.clientId ?: HOST_ID

    private fun identity(go: GameObject): NetworkIdentity? =
        go.getComponent<NetworkIdentity>()?.takeIf { it.netId != 0 }

    private fun netId(go: GameObject): Int? = identity(go)?.netId
}

/**
 * The session side of replicated objects: the host adopts the scene's NetworkIdentity objects, clients find the same
 * scene objects by guid and wait for the host's scene before spawning. Each step every peer makes the bodies it has
 * authority over dynamic and the others kinematic proxies ([simulatesLocally]); clients upload what they own with
 * owner authority.
 */
internal class SessionObjectSync(
    private val link: SessionLink,
    private val scenes: SceneSync,
    private val world: NetWorld,
    val objects: NetObjects,
) {
    private val linear = Vector3f()
    private val angular = Vector3f()

    init {
        scenes.loaded = {
            link.server?.let(::replaceObjects)
            link.client?.flushPendingSpawns()
        }
    }

    /** Host start: reads velocities from the bodies, reports refused uploads and adopts the loaded scene. */
    fun attach(server: ReplicationServer) {
        server.velocitySource = world.bodies::velocity
        server.onOwnerChanged = { netId, go, owner -> if (owner == HOST_ID) takeOver(server, netId, go) }
        server.onOwnerRefused = { id, netId, reason ->
            link.log("owner update of object $netId from player $id refused: $reason")
        }
        adoptScene(server)
    }

    fun newClient(transport: Transport, config: NetConfig): ReplicationClient {
        val entities = world.entities
        val c = ReplicationClient(
            transport,
            config = config,
            spawner = { _, _, prefabId -> entities.spawn(prefabId) },
            despawner = entities::despawn,
        )
        c.adopter = { guid -> entities.sceneObjects().firstOrNull { it.guid == guid } }
        c.spawnGate = { link.synced && !scenes.loading }
        c.velocitySource = world.bodies::velocity
        c.velocitySink = { go, l, a ->
            world.bodies.setSimulated(go, true)
            world.bodies.place(go)
            world.bodies.setVelocity(go, l, a)
        }
        return c
    }

    /** After the network poll: late spawns, owner uploads, then dynamic or kinematic bodies. */
    fun step() {
        link.client?.let {
            it.flushPendingSpawns()
            it.sendOwnerStates()
        }
        syncBodies()
    }

    /** After a scene load. What was spawned in a scene that stayed open is still there: it goes, as on the clients. */
    private fun replaceObjects(server: ReplicationServer) {
        val spawned = server.netIds.filterNot(server::isAdopted).mapNotNull(server::gameObject)
        server.netIds.forEach(server::despawn)
        val present = world.entities.sceneObjects()
        spawned.filter { go -> present.any { it === go } }.forEach(world.entities::despawn)
        adoptScene(server)
    }

    /** Scene objects with a NetworkIdentity, in guid order: every peer holds the same ones. */
    private fun adoptScene(server: ReplicationServer) {
        world.entities.sceneObjects()
            .filter { it.getComponent<NetworkIdentity>() != null }
            .sortedBy { it.guid }
            .forEach { server.adopt(it) }
    }

    /** The host simulates an object it got back, from the last accepted upload's velocities. */
    private fun takeOver(server: ReplicationServer, netId: Int, go: GameObject) {
        if (go.getComponent<NetworkIdentity>()?.authority != NetAuthority.OWNER) return
        world.bodies.setSimulated(go, true)
        world.bodies.place(go)
        if (server.ownerVelocity(netId, linear, angular)) world.bodies.setVelocity(go, linear, angular)
    }

    private fun syncBodies() {
        val server = link.server
        val client = link.client
        val ids = server?.netIds ?: client?.netIds ?: return
        val localId = objects.localId
        for (id in ids) {
            val go = server?.gameObject(id) ?: client?.gameObject(id)
            val ident = go?.getComponent<NetworkIdentity>() ?: continue
            val simulated = simulatesLocally(ident, localId, isHost = client == null)
            world.bodies.setSimulated(go, simulated)
            if (!simulated) world.bodies.place(go)
        }
    }
}
