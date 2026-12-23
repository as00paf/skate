package com.pafoid.skate.engine.net

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import java.nio.BufferUnderflowException

/**
 * Server-authoritative replication. Drive it from a single thread, once per fixed step: [poll], then
 * [processInputs] (the game steps each client's objects with that input), then [tick].
 * Snapshots are sent every `snapshotIntervalTicks`, delta compressed against the last snapshot each client acked,
 * and tell each client the last input sequence applied for it (client-side prediction).
 *
 * Owner-authority objects ([NetAuthority.OWNER]) are simulated by their owner, which uploads their pose; each upload
 * passes [OwnerChecks] or is refused with a correction to the last accepted pose. [setOwner] moves ownership. The host's
 * copy follows the accepted uploads, written at every [poll] over whatever else moved it; snapshots carry the uploads
 * themselves.
 */
class ReplicationServer(
    private val transport: Transport,
    val schema: ReplicationSchema = ReplicationSchema(),
    val config: NetConfig = NetSettings.config,
) : TransportListener {
    private class Slot(val connection: Connection, val clientId: Int) {
        var name = ""
        var ready = false
        var lastAckedTick = 0
        val history = ArrayDeque<Pair<Int, Map<Int, IntArray>>>()
        val inputs = ServerInputQueue()
    }

    private val objects = LinkedHashMap<Int, GameObject>()
    private val sceneKeys = HashMap<Int, String>()
    private val owners = HashMap<Int, OwnerTrack>()
    private val ownerChecks = OwnerChecks(config, schema)
    private val slots = LinkedHashMap<ConnectionId, Slot>()
    private var nextNetId = 1
    private var nextClientId = 1

    var currentTick = 0
        private set

    var onClientJoined: (clientId: Int, name: String) -> Unit = { _, _ -> }
    var onClientLeft: (clientId: Int) -> Unit = {}

    /** Reads the velocities of an object this host simulates, for [setOwner]; zeros by default. */
    var velocitySource: (go: GameObject, linear: Vector3f, angular: Vector3f) -> Unit = { _, _, _ -> }

    /** Called after [setOwner] (also when the host takes back the objects of a player who left). */
    var onOwnerChanged: (netId: Int, go: GameObject, ownerClientId: Int) -> Unit = { _, _, _ -> }

    /** Called when an owner's upload is refused; the owner gets a correction. */
    var onOwnerRefused: (clientId: Int, netId: Int, reason: String) -> Unit = { _, _, _ -> }

    /** Asked when a client says hello: a failure refuses it, null admits it. */
    var admission: (name: String) -> NetFailure? = { null }

    /** Per-tick states kept for lag compensation ([NetConfig.lagCompensationMs]). */
    val stateHistory = StateHistory(schema, maxOf(1, config.lagCompensationMs * config.tickRate / 1000 + 1))
    private val rewinder = Rewinder(schema)

    val clientCount: Int get() = slots.values.count { it.ready }

    fun start(port: Int) = transport.listen(port)

    fun stop() = transport.close()

    fun poll(nowMs: Long) {
        transport.poll(this, nowMs)
        for ((id, track) in owners) {
            if (track.owner == SERVER_OWNER) continue
            objects[id]?.let { schema.apply(it, track.shownAt(currentTick, config.snapshotIntervalTicks, schema)) }
        }
    }

    /** Starts replicating [go]; returns its network id. [prefabId] tells clients what to instantiate. */
    fun spawn(go: GameObject, prefabId: String, ownerClientId: Int = SERVER_OWNER): Int {
        val ident = go.getComponent<NetworkIdentity>() ?: NetworkIdentity().also { go.addComponent(it) }
        ident.prefabId = prefabId
        return register(go, ident, ownerClientId, sceneKey = null)
    }

    /**
     * Starts replicating [go], an object of the loaded scene that every peer also loaded: clients find their own copy
     * by its guid ([GameObject.guid]) instead of spawning one. Returns its network id.
     */
    fun adopt(go: GameObject, ownerClientId: Int = SERVER_OWNER): Int {
        val ident = go.getComponent<NetworkIdentity>() ?: NetworkIdentity().also { go.addComponent(it) }
        return register(go, ident, ownerClientId, sceneKey = go.guid)
    }

    private fun register(go: GameObject, ident: NetworkIdentity, ownerClientId: Int, sceneKey: String?): Int {
        val id = nextNetId++
        ident.netId = id
        ident.ownerClientId = ownerClientId
        objects[id] = go
        if (sceneKey != null) sceneKeys[id] = sceneKey
        trackOwner(id, go, ident)
        val msg = spawnMessage(id, go)
        slots.values.filter { it.ready }.forEach { it.connection.send(Channel.RELIABLE_ORDERED, msg) }
        return id
    }

    /** Owner-authority objects keep the last accepted pose; the first upload is checked against the spawn pose. */
    private fun trackOwner(netId: Int, go: GameObject, ident: NetworkIdentity) {
        if (ident.authority != NetAuthority.OWNER) return
        val track = OwnerTrack(ident.ownerClientId, schema.capture(go), Vector3f(), Vector3f())
        if (ident.ownerClientId == SERVER_OWNER) velocitySource(go, track.linear, track.angular)
        track.restart(track.state, currentTick)
        owners[netId] = track
    }

    /**
     * Gives [netId] to player [ownerClientId] ([SERVER_OWNER] for the host). For an owner-authority object the new
     * owner simulates it from its current pose and velocities: the host's own when it simulated it, otherwise the old
     * owner's last accepted upload. False when [netId] is not replicated or the player is not here.
     */
    fun setOwner(netId: Int, ownerClientId: Int): Boolean {
        val present = ownerClientId == SERVER_OWNER || slotOf(ownerClientId)?.ready == true
        val ident = objects[netId]?.takeIf { present }?.getComponent<NetworkIdentity>() ?: return false
        val go = objects.getValue(netId)
        val track = owners[netId]
        val pose = stateOf(netId, go)
        if (track != null) {
            if (track.owner == SERVER_OWNER) velocitySource(go, track.linear, track.angular)
            track.owner = ownerClientId
            track.restart(pose, currentTick)
            schema.apply(go, pose)
        }
        ident.ownerClientId = ownerClientId
        val w = NetWriter(96)
        w.writeByte(MessageType.OWNER_CHANGE)
        w.writeVarInt(netId)
        w.writeVarInt(ownerClientId)
        w.writeVarInt(track?.correction ?: 0)
        OwnerCodec.writeBody(w, pose, track?.linear ?: Vector3f(), track?.angular ?: Vector3f())
        val msg = w.toByteArray()
        slots.values.filter { it.ready }.forEach { it.connection.send(Channel.RELIABLE_ORDERED, msg) }
        onOwnerChanged(netId, go, ownerClientId)
        return true
    }

    /** What everyone else gets of [go]: the last accepted upload of a player's own object, else its state here. */
    private fun stateOf(netId: Int, go: GameObject): IntArray =
        owners[netId]?.takeIf { it.owner != SERVER_OWNER }?.state ?: schema.capture(go)

    /** Last accepted velocities of an owner-authority object into [linear] and [angular]; false for other objects. */
    fun ownerVelocity(netId: Int, linear: Vector3f, angular: Vector3f): Boolean {
        val track = owners[netId] ?: return false
        linear.set(track.linear)
        angular.set(track.angular)
        return true
    }

    /** Owner uploads of [netId] this host refused so far. */
    fun refusedUploads(netId: Int): Int = owners[netId]?.refused ?: 0

    fun despawn(netId: Int) {
        if (objects.remove(netId) == null) return
        sceneKeys.remove(netId)
        owners.remove(netId)
        val msg = NetWriter(8).also { it.writeByte(MessageType.DESPAWN); it.writeVarInt(netId) }.toByteArray()
        slots.values.filter { it.ready }.forEach { it.connection.send(Channel.RELIABLE_ORDERED, msg) }
    }

    fun gameObject(netId: Int): GameObject? = objects[netId]

    /** True for an object of the loaded scene ([adopt]), false for a spawned one. */
    fun isAdopted(netId: Int): Boolean = netId in sceneKeys

    private val joinListeners = ArrayList<(clientId: Int) -> Unit>()

    /**
     * Calls [listener] with each client's id once it has joined, after [onClientJoined] and after the spawn messages
     * of the objects already replicated, so [sendEvent] to that client arrives after them.
     */
    fun addClientJoinedListener(listener: (clientId: Int) -> Unit) { joinListeners += listener }

    /**
     * Sends a game event reliably, in order with spawns and despawns: to client [toClientId], or to every
     * joined client when null. [type] is a [NetEventType]; [payload] is read by the client's [ReplicationClient.onEvent].
     */
    fun sendEvent(type: Int, payload: ByteArray, toClientId: Int? = null) {
        val msg = NetEventCodec.encode(type, payload)
        slots.values.filter { it.ready && (toClientId == null || it.clientId == toClientId) }
            .forEach { it.connection.send(Channel.RELIABLE_ORDERED, msg) }
    }

    private val clientEventHandlers = HashMap<Int, (clientId: Int, NetReader) -> Unit>()

    /** Handles client events of [type] ([ReplicationClient.sendEvent]) from joined clients; the last handler wins. */
    fun onEvent(type: Int, handler: (clientId: Int, NetReader) -> Unit) { clientEventHandlers[type] = handler }

    /** Network ids of the replicated objects, in spawn order. */
    val netIds: List<Int> get() = objects.keys.toList()

    fun rttMs(clientId: Int): Float = slotOf(clientId)?.connection?.rttMs ?: 0f

    /**
     * Refuses a joined client: it gets [failure] as a rejection and closes its connection, and this server stops
     * replicating to it now ([onClientLeft] runs).
     */
    fun kick(clientId: Int, failure: NetFailure) {
        val slot = slotOf(clientId)?.takeIf { it.ready } ?: return
        returnOwned(clientId)
        slot.ready = false
        reject(slot, failure)
        onClientLeft(clientId)
    }

    /** The host takes over the owner-authority objects of a player who left, so they do not freeze in place. */
    private fun returnOwned(clientId: Int) {
        owners.filterValues { it.owner == clientId }.keys.sorted().forEach { setOwner(it, SERVER_OWNER) }
    }

    fun ownedBy(clientId: Int): List<GameObject> =
        objects.values.filter { it.getComponent<NetworkIdentity>()?.ownerClientId == clientId }

    /** Applies at most one queued input per client through [handler]. Call between [poll] and [tick]. */
    fun processInputs(handler: (clientId: Int, payload: ByteArray) -> Unit) {
        for (slot in slots.values) {
            if (!slot.ready) continue
            val cmd = slot.inputs.take() ?: continue
            handler(slot.clientId, cmd.payload)
        }
    }

    fun lastProcessedInput(clientId: Int): Int = slotOf(clientId)?.inputs?.lastProcessedSeq ?: 0

    /** Server tick [clientId] was rendering when it sent the input applied last, clamped to the lag compensation window. */
    fun viewTickOf(clientId: Int): Double {
        val view = slotOf(clientId)?.inputs?.viewTick ?: return currentTick.toDouble()
        return view.coerceIn(stateHistory.oldestTick.toDouble(), currentTick.toDouble())
    }

    /**
     * Lag compensation: runs [block] with every object not owned by [clientId] moved back to where that client saw
     * it ([viewTickOf]); Transforms are restored exactly afterwards. Use for hit tests on that client's input.
     */
    fun <T> rewound(clientId: Int, block: () -> T): T = rewinder.rewound(objects, stateHistory, viewTickOf(clientId),
        skip = { _, go -> go.getComponent<NetworkIdentity>()?.ownerClientId == clientId }, block = block)

    private fun slotOf(clientId: Int): Slot? = slots.values.firstOrNull { it.clientId == clientId }

    fun tick() {
        currentTick++
        val record = config.lagCompensationMs > 0
        val snapshot = currentTick % config.snapshotIntervalTicks == 0
        if (!record && !snapshot) return
        val states = objects.keys.sorted().associateWith { stateOf(it, objects.getValue(it)) }
        if (record) stateHistory.record(currentTick, states)
        if (!snapshot) return
        for (slot in slots.values) if (slot.ready) sendSnapshot(slot, states)
    }

    private fun spawnMessage(netId: Int, go: GameObject): ByteArray {
        val ident = go.requireComponent<NetworkIdentity>()
        val sceneKey = sceneKeys[netId]
        val w = NetWriter(64)
        w.writeByte(MessageType.SPAWN)
        w.writeVarInt(netId)
        w.writeVarInt(ident.ownerClientId)
        w.writeByte(SpawnFlags.of(ident.authority, adopted = sceneKey != null))
        w.writeString(sceneKey ?: ident.prefabId)
        stateOf(netId, go).forEach { w.writeZigZag(it) }
        return w.toByteArray()
    }

    private fun sendSnapshot(slot: Slot, states: Map<Int, IntArray>) {
        val baseline = slot.history.firstOrNull { it.first == slot.lastAckedTick && slot.lastAckedTick != 0 }
        val deltas = states.mapNotNull { (id, s) -> SnapshotCodec.delta(id, s, baseline?.second?.get(id)) }

        val parts = ArrayList<List<ObjectDelta>>()
        var cur = ArrayList<ObjectDelta>()
        var size = 0
        for (d in deltas) {
            val sz = SnapshotCodec.encodedSize(d)
            if (cur.isNotEmpty() && size + sz > PART_BUDGET) { parts += cur; cur = ArrayList(); size = 0 }
            cur += d; size += sz
        }
        parts += cur

        require(parts.size <= 255) { "Too many snapshot parts" }
        parts.forEachIndexed { i, objs ->
            val w = NetWriter(256)
            w.writeByte(MessageType.SNAPSHOT)
            w.writeVarInt(currentTick)
            w.writeVarInt(baseline?.first ?: 0)
            w.writeVarInt(slot.inputs.lastProcessedSeq)
            w.writeByte(i); w.writeByte(parts.size)
            w.writeVarInt(objs.size)
            objs.forEach { SnapshotCodec.writeObject(w, it) }
            slot.connection.send(Channel.UNRELIABLE_SEQUENCED, w.toByteArray())
        }
        slot.history.addLast(currentTick to states)
        while (slot.history.size > HISTORY) slot.history.removeFirst()
    }

    override fun onConnected(connection: Connection) {
        slots[connection.id] = Slot(connection, nextClientId++)
    }

    override fun onDisconnected(connection: Connection, reason: String) {
        val slot = slots[connection.id] ?: return
        if (slot.ready) returnOwned(slot.clientId)
        slots.remove(connection.id)
        if (slot.ready) onClientLeft(slot.clientId)
    }

    override fun onMessage(connection: Connection, channel: Channel, payload: ByteArray) {
        val slot = slots[connection.id] ?: return
        try {
            val r = NetReader(payload)
            when (r.readByte()) {
                MessageType.HELLO -> onHello(slot, r)
                MessageType.SNAPSHOT_ACK -> if (slot.ready) slot.lastAckedTick = maxOf(slot.lastAckedTick, r.readVarInt())
                MessageType.INPUT -> if (slot.ready) slot.inputs.receive(InputCodec.read(r))
                MessageType.EVENT -> if (slot.ready) clientEventHandlers[r.readVarInt()]?.invoke(slot.clientId, r)
                MessageType.OWNER_STATE -> onOwnerStates(slot, r)
            }
        } catch (_: IllegalArgumentException) {
        } catch (_: BufferUnderflowException) {
        }
    }

    private fun onHello(slot: Slot, r: NetReader) {
        if (slot.ready) return
        val version = r.readVarInt()
        val name = r.readString()
        if (version != config.protocolVersion) {
            val reason = JoinMessages.protocolMismatch(config.protocolVersion, version)
            return reject(slot, NetFailure(NetCause.VERSION_MISMATCH, reason))
        }
        if (clientCount >= config.maxPlayers) {
            return reject(slot, NetFailure(NetCause.SERVER_FULL, TransportReason.SERVER_FULL))
        }
        admission(name)?.let { return reject(slot, it) }
        slot.name = name
        slot.ready = true
        val w = NetWriter(16)
        w.writeByte(MessageType.WELCOME)
        w.writeVarInt(slot.clientId); w.writeVarInt(config.tickRate); w.writeVarInt(config.snapshotRate); w.writeVarInt(currentTick)
        slot.connection.send(Channel.RELIABLE_ORDERED, w.toByteArray())
        objects.forEach { (id, go) -> slot.connection.send(Channel.RELIABLE_ORDERED, spawnMessage(id, go)) }
        onClientJoined(slot.clientId, name)
        joinListeners.forEach { it(slot.clientId) }
    }

    /** Applies an upload that passes [OwnerChecks] to the host's copy; a refused one gets a correction. */
    private fun onOwnerStates(slot: Slot, r: NetReader) {
        if (!slot.ready) return
        OwnerCodec.readStates(r, schema.fieldCount).forEach { onOwnerState(slot, it) }
    }

    private fun onOwnerState(slot: Slot, s: OwnerState) {
        val track = owners[s.netId]?.takeIf { it.owner == slot.clientId && s.correction >= it.correction } ?: return
        val elapsed = (currentTick - track.acceptedTick).toFloat() / config.tickRate
        val refusal = ownerChecks.refusal(track.state, s.state, s.linear, elapsed)
        if (refusal != null) refuse(slot, s.netId, track, refusal) else accept(track, s)
    }

    private fun refuse(slot: Slot, netId: Int, track: OwnerTrack, reason: String) {
        track.refused++
        track.correction++
        val w = NetWriter(96)
        w.writeByte(MessageType.OWNER_CORRECTION)
        w.writeVarInt(netId)
        w.writeVarInt(track.correction)
        OwnerCodec.writeBody(w, track.state, track.linear, track.angular)
        slot.connection.send(Channel.RELIABLE_ORDERED, w.toByteArray())
        onOwnerRefused(slot.clientId, netId, reason)
    }

    private fun accept(track: OwnerTrack, s: OwnerState) {
        track.accept(s.state, currentTick)
        track.linear.set(s.linear)
        track.angular.set(s.angular)
    }

    private fun reject(slot: Slot, failure: NetFailure) {
        val w = NetWriter(64)
        w.writeByte(MessageType.REJECT)
        w.writeString(failure.reason)
        w.writeString(failure.cause.wireName)
        slot.connection.send(Channel.RELIABLE_ORDERED, w.toByteArray())
    }
}

private const val PART_BUDGET = 800
private const val HISTORY = 32
