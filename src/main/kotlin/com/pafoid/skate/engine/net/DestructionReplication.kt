package com.pafoid.skate.engine.net

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.events.DestructibleDamaged
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.WorldPose
import com.pafoid.skate.engine.physics3d.destruction.DestructionService
import org.joml.Quaternionf
import org.joml.Vector3f

/** Types of [ReplicationServer.sendEvent] events. The engine uses 1..63; games number theirs from [FIRST_GAME]. */
object NetEventType {
    /** A replicated prop broke: [FracturedMessage]. */
    const val FRACTURED = 1
    const val FIRST_GAME = 64
}

/** Wire format of an event: message type, event type, payload. */
internal object NetEventCodec {
    fun encode(type: Int, payload: ByteArray): ByteArray {
        require(type > 0) { "Event type must be positive, got $type" }
        val w = NetWriter(8 + payload.size)
        w.writeByte(MessageType.EVENT)
        w.writeVarInt(type)
        w.writeBytes(payload)
        return w.toByteArray()
    }
}

/**
 * Replicated [DestructibleComponent] state (PHY-29 §10, NET-15): `integrity` at 1/16 point and `broken`. Clients
 * mirror `integrity` for hit feedback and UI; they never break a prop from a snapshot: breaks arrive as a
 * [FracturedMessage], and a broken prop stops being replicated. Add it to the [ReplicationSchema] of a game with
 * networked destructibles, on the server and every client.
 */
object DestructibleReplicator : ComponentReplicator {
    const val INTEGRITY_SCALE = 16f

    override val fieldCount = 2

    override fun capture(go: GameObject, out: IntArray, offset: Int) {
        val d = go.getComponent<DestructibleComponent>() ?: return
        out[offset] = Quantize.toInt(d.integrity, INTEGRITY_SCALE)
        out[offset + 1] = if (d.broken) 1 else 0
    }

    override fun apply(go: GameObject, values: IntArray, offset: Int) {
        val d = go.getComponent<DestructibleComponent>() ?: return
        d.integrity = Quantize.toFloat(values[offset], INTEGRITY_SCALE)
    }
}

/**
 * A replicated prop broke on the server (PHY-29 §10): its [netId], the break [point] in the prop's own frame in
 * millimetres (so every client computes the same runtime pieces, §6.4.4), the [impulse] that broke it and its runtime
 * fracture [seed]. [late] marks a replay for a client that joined after the break: it shows the remains, never
 * debris; it then carries what the client's spawner needs to find the object ([ownerClientId], [prefabId]).
 */
data class FracturedMessage(
    val netId: Int,
    val pointMm: IntArray,
    val impulse: Float,
    val seed: Long,
    val late: Boolean = false,
    val ownerClientId: Int = SERVER_OWNER,
    val prefabId: String = "",
) {
    init { require(pointMm.size == 3) { "pointMm needs x, y, z" } }

    /** The break point in the prop's frame, in metres. */
    fun localPoint(out: Vector3f = Vector3f()): Vector3f =
        out.set(pointMm[0] / MM_PER_M, pointMm[1] / MM_PER_M, pointMm[2] / MM_PER_M)

    fun write(w: NetWriter) {
        w.writeVarInt(netId)
        pointMm.forEach { w.writeZigZag(it) }
        w.writeFloat(impulse)
        w.writeVarLong(seed)
        w.writeBool(late)
        if (late) {
            w.writeVarInt(ownerClientId)
            w.writeString(prefabId)
        }
    }

    fun encode(): ByteArray = NetWriter(32 + prefabId.length).also { write(it) }.toByteArray()

    override fun equals(other: Any?): Boolean = other is FracturedMessage && netId == other.netId &&
        pointMm.contentEquals(other.pointMm) && impulse == other.impulse && seed == other.seed && late == other.late &&
        ownerClientId == other.ownerClientId && prefabId == other.prefabId

    override fun hashCode(): Int = (netId * 31 + pointMm.contentHashCode()) * 31 + seed.hashCode()

    companion object {
        const val MM_PER_M = 1000f

        fun read(r: NetReader): FracturedMessage {
            val netId = r.readVarInt()
            val point = IntArray(3) { r.readZigZag() }
            val impulse = r.readFloat()
            val seed = r.readVarLong()
            val late = r.readBool()
            return if (late) FracturedMessage(netId, point, impulse, seed, true, r.readVarInt(), r.readString())
            else FracturedMessage(netId, point, impulse, seed)
        }

        /** [world] in [prop]'s frame, quantized to millimetres. */
        fun localPointMm(prop: GameObject, world: Vector3f): IntArray {
            val pose = WorldPose.of(prop)
            val local = Vector3f(world).sub(pose.position).rotate(Quaternionf(pose.rotation).conjugate())
            if (pose.scale.x != 0f) local.x /= pose.scale.x
            if (pose.scale.y != 0f) local.y /= pose.scale.y
            if (pose.scale.z != 0f) local.z /= pose.scale.z
            return mm(local)
        }

        /** [local] in millimetres. */
        fun mm(local: Vector3f): IntArray = intArrayOf(mm(local.x), mm(local.y), mm(local.z))

        /** [local] (in [prop]'s frame) in world space, with [prop]'s pose on this peer. */
        fun worldPoint(prop: GameObject, local: Vector3f): Vector3f {
            val pose = WorldPose.of(prop)
            return Vector3f(local).mul(pose.scale).rotate(pose.rotation).add(pose.position)
        }

        private fun mm(v: Float): Int = if (v.isFinite()) Math.round(v * MM_PER_M) else 0
    }
}

/**
 * Server half of replicated destruction (PHY-29 §10, NET-15). Only the server damages and breaks props. When a
 * replicated prop (one [ReplicationServer.spawn]ed) breaks, every client gets a reliable [FracturedMessage] before
 * the prop's despawn, and clients that join later get it as a replay ([FracturedMessage.late]). Listens to
 * [Fractured] on the server's [events] (the bus its `DestructionSystem` publishes on).
 */
class DestructionReplicationServer(private val server: ReplicationServer, events: EventSystem) {
    private val broken = LinkedHashMap<Int, FracturedMessage>()

    /** Replicated props broken so far (replayed to late joiners), in break order. */
    val brokenCount: Int get() = broken.size

    init {
        events.subscribe<Fractured> { onFractured(it) }
        server.addClientJoinedListener { clientId ->
            broken.values.forEach { server.sendEvent(NetEventType.FRACTURED, it.encode(), toClientId = clientId) }
        }
    }

    private fun onFractured(event: Fractured) {
        val prop = event.target
        val identity = prop.getComponent<NetworkIdentity>() ?: return
        val netId = identity.netId
        if (netId == 0 || server.gameObject(netId) !== prop) return
        val destructible = prop.getComponent<DestructibleComponent>()
        val seed = event.seed.takeIf { it != 0L } ?: destructible?.fractureSeed ?: 0L
        // A runtime break (Fractured.seed set) keeps the prop-local point it cut at; send that one so late joiners
        // rebuild the same base. A pre-fractured, SWAP or REMOVE break never sets it.
        val cutPoint = destructible?.takeIf { event.seed != 0L && it.fractureSeed == event.seed }?.fracturePoint
        val message = FracturedMessage(
            netId = netId,
            pointMm = cutPoint?.let { FracturedMessage.mm(it) } ?: FracturedMessage.localPointMm(prop, event.point),
            impulse = if (event.impulse.isFinite()) event.impulse.coerceAtLeast(0f) else 0f,
            seed = seed,
        )
        server.sendEvent(NetEventType.FRACTURED, message.encode())
        broken[netId] = message.copy(late = true, ownerClientId = identity.ownerClientId, prefabId = identity.prefabId)
        server.despawn(netId)
    }
}

/**
 * Client half of replicated destruction (PHY-29 §10, NET-15, NET-16): a [FracturedMessage] breaks the local copy of
 * the prop through the client's own [destruction] service with the server's impulse and runtime seed, so it spawns the
 * same pieces locally (each client simulates its own cosmetic debris). A replay for a late joiner shows the remains
 * through [DestructionService.showBroken] (anchored pieces, broken prefab or a rebuilt runtime base), without debris
 * or effects.
 *
 * The client's `DestructionSystem` must not break props on its own: build it on [clientDestructionEvents], so it never
 * hears local collisions.
 */
class DestructionReplicationClient(
    private val client: ReplicationClient,
    private val destruction: DestructionService,
    /** Takes a broken prop out of the scene when the destruction service can't break or show it (not destructible here). */
    private val removeRemains: (GameObject) -> Unit = ::removeFromScene,
) {
    /** Breaks received live, and late-join replays applied (tests, stats). */
    var liveBreaks = 0
        private set
    var lateRemains = 0
        private set

    init {
        client.onEvent(NetEventType.FRACTURED) { onFractured(FracturedMessage.read(it)) }
    }

    private fun onFractured(message: FracturedMessage) {
        if (message.late) return applyLate(message)
        val prop = client.release(message.netId) ?: return
        liveBreaks++
        val world = FracturedMessage.worldPoint(prop, message.localPoint())
        if (!destruction.breakNow(prop, world, message.impulse, message.seed.takeIf { it != 0L })) removeRemains(prop)
    }

    private fun applyLate(message: FracturedMessage) {
        val prop = client.resolve(message.netId, message.ownerClientId, message.prefabId) ?: return
        client.release(message.netId)
        lateRemains++
        val seed = message.seed.takeIf { it != 0L }
        if (!destruction.showBroken(prop, seed, if (seed != null) message.localPoint() else null)) {
            prop.getComponent<DestructibleComponent>()?.broken = true
            removeRemains(prop)
        }
    }
}

/**
 * The event bus for a client's `DestructionSystem` (NET-15): it carries no collisions or hits, so the client never
 * damages or breaks a prop itself, and it forwards the system's [Fractured] and [DestructibleDamaged] to [main] for
 * sounds and effects.
 */
fun clientDestructionEvents(main: EventSystem): EventSystem = EventSystem().also { bus ->
    bus.subscribe<Fractured> { main.publish(it) }
    bus.subscribe<DestructibleDamaged> { main.publish(it) }
}

private fun removeFromScene(go: GameObject) {
    go.parent?.removeChild(go)
    go.destroy()
}
