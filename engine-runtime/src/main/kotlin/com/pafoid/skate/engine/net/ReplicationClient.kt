package com.pafoid.skate.engine.net

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import java.nio.BufferUnderflowException

/**
 * Client side of replication: spawns/despawns objects through the game supplied [spawner]/[despawner]
 * and drives their replicated components from interpolated snapshots. Drive it from a single thread:
 * [poll] then [update] every frame, and [sendInput] once per fixed step.
 *
 * With a [prediction] step, the object owned by this client is not interpolated: it is predicted from local
 * input and reconciled with each snapshot ([ClientPredictor]).
 *
 * Objects this client owns with [NetAuthority.OWNER] are simulated here: they are not interpolated, and
 * [sendOwnerStates] uploads their pose. Scene objects the host adopted are found with [adopter] by guid. Spawns
 * wait while [spawnGate] is false (the scene they belong to is not loaded yet) until [flushPendingSpawns].
 */
class ReplicationClient(
    private val transport: Transport,
    val schema: ReplicationSchema = ReplicationSchema(),
    val config: NetConfig = NetSettings.config,
    /** Creates the object for a spawn message (prefab lookup is game-defined); null to ignore it. */
    private val spawner: (netId: Int, ownerClientId: Int, prefabId: String) -> GameObject?,
    private val despawner: (GameObject) -> Unit = {},
    prediction: PredictionStep? = null,
) : TransportListener {
    enum class State { DISCONNECTED, CONNECTING, CONNECTED, REJECTED }

    private class PendingSnapshot(val baselineTick: Int, val partCount: Int, val ackedInput: Int) {
        val parts = HashMap<Int, List<ObjectDelta>>()
    }

    private var connection: Connection? = null
    private var playerName = "player"
    private val objects = HashMap<Int, GameObject>()
    private val adopted = HashSet<Int>()
    private val tombstones = HashSet<Int>()
    private val pending = HashMap<Int, PendingSnapshot>()
    private val history = ArrayDeque<Pair<Int, Map<Int, IntArray>>>()
    private val interpolator = SnapshotInterpolator(schema)
    private val clock = ClientClock(config)
    private val unackedInputs = ArrayDeque<InputCommand>()
    private var inputSeq = 0
    private val owned = sortedSetOf<Int>()
    private val corrections = HashMap<Int, Int>()
    private val pendingSpawns = LinkedHashMap<Int, PendingSpawn>()
    private var ownerSteps = 0

    private class PendingSpawn(
        var owner: Int,
        val authority: NetAuthority,
        val adopted: Boolean,
        val key: String,
        var initial: IntArray,
    ) {
        var correction = 0
    }

    /** Finds this client's copy of an adopted scene object by guid; null when it has none. */
    var adopter: (guid: String) -> GameObject? = { null }

    /** False while spawns must wait (their scene is still loading): they are kept for [flushPendingSpawns]. */
    var spawnGate: () -> Boolean = { true }

    /** Reads the velocities of an object this client simulates, for [sendOwnerStates]; zeros by default. */
    var velocitySource: (go: GameObject, linear: Vector3f, angular: Vector3f) -> Unit = { _, _, _ -> }

    /**
     * Sets the velocities of an object this client starts simulating or must snap back (an ownership transfer or a
     * host correction), right after its pose was applied.
     */
    var velocitySink: (go: GameObject, linear: Vector3f, angular: Vector3f) -> Unit = { _, _, _ -> }

    /** Network ids of the owner-authority objects this client simulates, ascending. */
    val ownedNetIds: Set<Int> get() = owned

    /** Corrections the host sent for this client's uploads so far. */
    var correctionsReceived = 0
        private set

    val predictor: ClientPredictor? = prediction?.let { ClientPredictor(schema, it, 1f / config.tickRate, maxPending = config.maxPendingInputs) }

    var predictedNetId = 0
        private set

    var state = State.DISCONNECTED
        private set
    var failure: NetFailure? = null
        private set
    val failureReason: String? get() = failure?.reason
    var clientId = -1
        private set
    var serverTickRate = config.tickRate
        private set

    val rttMs: Float get() = connection?.rttMs ?: 0f
    val objectCount: Int get() = objects.size
    fun gameObject(netId: Int): GameObject? = objects[netId]

    private val eventHandlers = HashMap<Int, (NetReader) -> Unit>()

    /** Handles server events of [type] ([ReplicationServer.sendEvent]); one handler per type, the last wins. */
    fun onEvent(type: Int, handler: (NetReader) -> Unit) { eventHandlers[type] = handler }

    /** Sends a game event to the server, reliably and in order; false when not connected. */
    fun sendEvent(type: Int, payload: ByteArray): Boolean {
        val c = connection?.takeIf { state == State.CONNECTED } ?: return false
        c.send(Channel.RELIABLE_ORDERED, NetEventCodec.encode(type, payload))
        return true
    }

    /** The server's tick as this client estimates it: the newest snapshot, plus local time and half the round trip. */
    val estimatedServerTick: Double
        get() = if (clock.latestSnapshotTick == 0) 0.0 else clock.estimatedServerTick + rttMs / 2000.0 * serverTickRate

    /**
     * Stops replicating [netId] without calling the despawner and returns its object, now the caller's (a broken prop
     * the local destruction system removes itself). Later snapshots and its despawn message are ignored.
     */
    fun release(netId: Int): GameObject? {
        tombstones += netId
        forget(netId)
        interpolator.remove(netId)
        if (netId == predictedNetId) { predictor?.detach(); predictedNetId = 0 }
        return objects.remove(netId)
    }

    /**
     * Stops replicating every object, before another scene loads: spawned ones go to the despawner, the scene's own
     * ones ([adopter]) stay, no longer replicated until the host adopts them again. Their despawn messages are ignored.
     */
    fun leaveScene() {
        for (netId in netIds) {
            val isSceneObject = netId in adopted
            val go = release(netId) ?: continue
            if (isSceneObject) go.getComponent<NetworkIdentity>()?.netId = 0 else despawner(go)
        }
    }

    /**
     * The object the game's spawner gives for an object this client never got a spawn message for (a prop broken
     * before it joined); not replicated. Null when the spawner ignores it.
     */
    fun resolve(netId: Int, ownerClientId: Int, prefabId: String): GameObject? =
        if (netId in objects) objects[netId] else spawner(netId, ownerClientId, prefabId)

    fun connect(host: String, port: Int, name: String = "player") {
        playerName = name
        state = State.CONNECTING
        failure = null
        transport.connect(host, port)
    }

    fun disconnect() {
        predictor?.detach(); predictedNetId = 0
        clearOwnership()
        connection?.close()
        transport.close()
        state = State.DISCONNECTED
    }

    fun poll(nowMs: Long) = transport.poll(this, nowMs)

    /** Sends at most [InputCodec.MAX_INPUT_PAYLOAD] bytes; returns the input sequence number, or 0 when not connected. */
    fun sendInput(payload: ByteArray): Int {
        if (state != State.CONNECTED) return 0
        require(payload.size <= InputCodec.MAX_INPUT_PAYLOAD) { "Input payload ${payload.size} > ${InputCodec.MAX_INPUT_PAYLOAD}" }
        val view16 = (clock.renderTick * 16).toInt().coerceAtLeast(0)
        val cmd = InputCommand(++inputSeq, payload.copyOf(), view16)
        unackedInputs.addLast(cmd)
        while (unackedInputs.size > config.inputRedundancy) unackedInputs.removeFirst()
        val w = NetWriter(64 + payload.size * unackedInputs.size)
        w.writeByte(MessageType.INPUT)
        InputCodec.write(w, view16, unackedInputs.toList())
        connection?.send(Channel.UNRELIABLE_SEQUENCED, w.toByteArray())
        predictor?.predict(cmd)
        return cmd.seq
    }

    /**
     * Uploads the pose and velocities of the objects this client owns with owner authority, at the snapshot rate:
     * call once per fixed step. Returns how many objects it sent (0 on steps between uploads).
     */
    fun sendOwnerStates(): Int {
        val due = ownerSteps++ % config.snapshotIntervalTicks == 0
        val c = connection?.takeIf { state == State.CONNECTED && due && owned.isNotEmpty() } ?: return 0
        val states = owned.mapNotNull { id ->
            val go = objects[id] ?: return@mapNotNull null
            val linear = Vector3f()
            val angular = Vector3f()
            velocitySource(go, linear, angular)
            OwnerState(id, corrections[id] ?: 0, schema.capture(go), linear, angular)
        }
        val perMessage = (MAX_MESSAGE_PAYLOAD - 8) / OwnerCodec.maxSize(schema.fieldCount)
        for (chunk in states.chunked(perMessage.coerceIn(1, OwnerCodec.MAX_STATES_PER_MESSAGE))) {
            val w = NetWriter(64 * chunk.size)
            w.writeByte(MessageType.OWNER_STATE)
            OwnerCodec.writeStates(w, chunk)
            c.send(Channel.UNRELIABLE_SEQUENCED, w.toByteArray())
        }
        return states.size
    }

    /**
     * Spawns what waited for [spawnGate], in arrival order. An adopted object whose guid is not found yet stays
     * pending (its scene may load later); a spawner that gives null drops the spawn.
     */
    fun flushPendingSpawns() {
        if (pendingSpawns.isEmpty() || !spawnGate()) return
        for (netId in pendingSpawns.keys.toList()) {
            val p = pendingSpawns.getValue(netId)
            val go = if (p.adopted) adopter(p.key) else spawner(netId, p.owner, p.key)
            if (go != null || !p.adopted) pendingSpawns.remove(netId)
            if (go != null) placePending(netId, go, p)
        }
    }

    private fun placePending(netId: Int, go: GameObject, p: PendingSpawn) {
        if (p.adopted) adopted += netId
        place(netId, go, p.owner, p.authority, p.initial)
        if (p.correction != 0 && netId in owned) corrections[netId] = p.correction
    }

    /** Network ids of the objects this client replicates, ascending. */
    val netIds: List<Int> get() = objects.keys.sorted()

    /** Advances the interpolation clock and writes interpolated state into the replicated objects. */
    fun update(dt: Float) {
        clock.advance(dt)
        if (clock.latestSnapshotTick == 0) return
        val renderTick = clock.renderTick
        for ((id, go) in objects) {
            if (id == predictedNetId || id in owned) continue
            interpolator.sample(id, renderTick)?.let { schema.apply(go, it) }
        }
        predictor?.render(dt)
    }

    override fun onConnected(connection: Connection) {
        this.connection = connection
        val w = NetWriter(32)
        w.writeByte(MessageType.HELLO); w.writeVarInt(config.protocolVersion); w.writeString(playerName)
        connection.send(Channel.RELIABLE_ORDERED, w.toByteArray())
    }

    override fun onConnectFailed(reason: String) {
        state = State.REJECTED
        failure = NetFailure(connectFailureCause(reason), reason)
    }

    override fun onDisconnected(connection: Connection, reason: String) {
        if (state != State.REJECTED) state = State.DISCONNECTED
        if (failure == null) failure = NetFailure(disconnectCause(reason), reason)
        this.connection = null
        predictor?.detach(); predictedNetId = 0
        clearOwnership()
        objects.values.forEach(despawner)
        objects.clear()
    }

    override fun onMessage(connection: Connection, channel: Channel, payload: ByteArray) {
        try {
            val r = NetReader(payload)
            when (r.readByte()) {
                MessageType.WELCOME -> {
                    clientId = r.readVarInt()
                    serverTickRate = r.readVarInt()
                    r.readVarInt()
                    r.readVarInt()
                    state = State.CONNECTED
                }
                MessageType.REJECT -> {
                    state = State.REJECTED
                    val reason = r.readString()
                    val cause = if (r.remaining > 0) NetCause.of(r.readString()) else null
                    failure = NetFailure(cause ?: NetCause.REFUSED, reason)
                    connection.close("rejected")
                }
                MessageType.SPAWN -> onSpawn(r)
                MessageType.DESPAWN -> onDespawn(r.readVarInt())
                MessageType.SNAPSHOT -> onSnapshotPart(r, connection)
                MessageType.OWNER_CHANGE -> onOwnerChange(r)
                MessageType.OWNER_CORRECTION -> onCorrection(r)
                MessageType.EVENT -> if (state == State.CONNECTED) {
                    val type = r.readVarInt()
                    eventHandlers[type]?.invoke(r)
                }
            }
        } catch (_: IllegalArgumentException) {
        } catch (_: BufferUnderflowException) {
        }
    }

    private fun onSpawn(r: NetReader) {
        val netId = r.readVarInt()
        val owner = r.readVarInt()
        val flags = r.readByte()
        val key = r.readString()
        val initial = IntArray(schema.fieldCount) { r.readZigZag() }
        if (netId in tombstones || netId in objects || netId in pendingSpawns) return
        val authority = if (flags and SpawnFlags.OWNER_AUTHORITY != 0) NetAuthority.OWNER else NetAuthority.SERVER
        val fromScene = flags and SpawnFlags.ADOPTED != 0
        if (!spawnGate()) {
            pendingSpawns[netId] = PendingSpawn(owner, authority, fromScene, key, initial)
            return
        }
        val go = if (fromScene) adopter(key) else spawner(netId, owner, key)
        if (go == null) {
            if (fromScene) pendingSpawns[netId] = PendingSpawn(owner, authority, true, key, initial)
            return
        }
        if (fromScene) adopted += netId
        place(netId, go, owner, authority, initial)
    }

    private fun place(netId: Int, go: GameObject, owner: Int, authority: NetAuthority, initial: IntArray) {
        val ident = go.getComponent<NetworkIdentity>() ?: NetworkIdentity().also { go.addComponent(it) }
        ident.netId = netId
        ident.ownerClientId = owner
        ident.authority = authority
        objects[netId] = go
        schema.apply(go, initial)
        val mine = owner == clientId
        if (mine && authority == NetAuthority.OWNER) {
            owned += netId
            interpolator.remove(netId)
            return
        }
        if (mine && attachPredicted(netId, go, initial)) return
        interpolator.add(netId, maxOf(clock.latestSnapshotTick, 1), initial)
    }

    private fun onDespawn(netId: Int) {
        tombstones += netId
        forget(netId)
        interpolator.remove(netId)
        if (netId == predictedNetId) { predictor?.detach(); predictedNetId = 0 }
        objects.remove(netId)?.let(despawner)
    }

    /** The first server-authority object this client owns is predicted when it has a prediction step. */
    private fun attachPredicted(netId: Int, go: GameObject, initial: IntArray): Boolean {
        val p = predictor?.takeIf { predictedNetId == 0 } ?: return false
        predictedNetId = netId
        p.attach(go, initial)
        return true
    }

    /** The host moved [NetworkIdentity.ownerClientId]: start or stop simulating the object here. */
    private fun onOwnerChange(r: NetReader) {
        val netId = r.readVarInt()
        val owner = r.readVarInt()
        val correction = r.readVarInt()
        val body = readBody(r)
        pendingSpawns[netId]?.let { it.owner = owner; it.initial = body.state; it.correction = correction }
        val go = objects[netId] ?: return
        val ident = go.getComponent<NetworkIdentity>()
        ident?.ownerClientId = owner
        if (ident?.authority != NetAuthority.OWNER) return
        if (owner == clientId) {
            owned += netId
            corrections[netId] = correction
            interpolator.remove(netId)
            schema.apply(go, body.state)
            velocitySink(go, body.linear, body.angular)
        } else if (owned.remove(netId)) {
            corrections.remove(netId)
            interpolator.add(netId, maxOf(clock.latestSnapshotTick, 1), body.state)
        }
    }

    /** The host refused an upload: snap back to its last accepted pose and velocities. */
    private fun onCorrection(r: NetReader) {
        val netId = r.readVarInt()
        val correction = r.readVarInt()
        val body = readBody(r)
        if (netId !in owned) return
        val go = objects[netId] ?: return
        corrections[netId] = correction
        correctionsReceived++
        schema.apply(go, body.state)
        velocitySink(go, body.linear, body.angular)
    }

    private fun readBody(r: NetReader): OwnerState {
        val state = IntArray(schema.fieldCount) { r.readZigZag() }
        return OwnerState(0, 0, state, OwnerCodec.readVector(r), OwnerCodec.readVector(r))
    }

    private fun forget(netId: Int) {
        owned.remove(netId)
        corrections.remove(netId)
        pendingSpawns.remove(netId)
        adopted.remove(netId)
    }

    private fun clearOwnership() {
        owned.clear()
        corrections.clear()
        pendingSpawns.clear()
        adopted.clear()
    }

    private fun onSnapshotPart(r: NetReader, connection: Connection) {
        val tick = r.readVarInt()
        val baselineTick = r.readVarInt()
        val ackedInput = r.readVarInt()
        val part = r.readByte()
        val partCount = r.readByte()
        if (partCount == 0 || part >= partCount || tick <= clock.latestSnapshotTick) return
        val objs = List(r.readVarInt()) { SnapshotCodec.readObject(r, schema.fieldCount) }

        val p = pending.getOrPut(tick) { PendingSnapshot(baselineTick, partCount, ackedInput) }
        p.parts[part] = objs
        if (p.parts.size < p.partCount) return
        pending.keys.removeAll { it <= tick }

        val baseline: Map<Int, IntArray>? = if (p.baselineTick == 0) null else history.firstOrNull { it.first == p.baselineTick }?.second
        if (p.baselineTick != 0 && baseline == null) return

        val full = HashMap<Int, IntArray>()
        baseline?.forEach { (id, s) -> if (id !in tombstones) full[id] = s }
        for (d in p.parts.values.flatten()) {
            if (d.netId in tombstones) continue
            full[d.netId] = SnapshotCodec.apply(d, full[d.netId], schema.fieldCount)
        }
        history.addLast(tick to full)
        while (history.size > HISTORY) history.removeFirst()
        for ((id, s) in full) {
            when (id) {
                predictedNetId -> predictor?.reconcile(p.ackedInput, s)
                in owned -> Unit
                else -> interpolator.add(id, tick, s)
            }
        }
        while (unackedInputs.isNotEmpty() && unackedInputs.first().seq <= p.ackedInput) unackedInputs.removeFirst()
        clock.onSnapshot(tick)

        val w = NetWriter(8)
        w.writeByte(MessageType.SNAPSHOT_ACK); w.writeVarInt(tick)
        connection.send(Channel.UNRELIABLE_SEQUENCED, w.toByteArray())
    }
}

private const val HISTORY = 32

private fun connectFailureCause(reason: String) = when (reason) {
    TransportReason.TIMEOUT -> NetCause.HOST_UNREACHABLE
    TransportReason.SERVER_FULL -> NetCause.SERVER_FULL
    else -> NetCause.REFUSED
}

private fun disconnectCause(reason: String) =
    if (reason == TransportReason.REMOTE_CLOSED) NetCause.HOST_LEFT else NetCause.CONNECTION_LOST
