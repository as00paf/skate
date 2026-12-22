package com.pafoid.skate.engine.net

import com.pafoid.skate.engine.platform.LobbyVisibility
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.lang.Long as JLong

/**
 * Networking tunables, saved in the project and edited in Project Settings > Network.
 * [protocolVersion] is the engine's wire format, not a project setting, so project files do not save it.
 */
@Serializable
data class NetConfig(
    val tickRate: Int = 60,
    val snapshotRate: Int = 20,
    val interpolationDelayMs: Int = 100,
    val maxPlayers: Int = 16,
    @Transient val protocolVersion: Int = 5,
    /** Server keeps this much per-tick history for lag compensation (0 disables it). */
    val lagCompensationMs: Int = 250,
    /** Each INPUT message repeats this many of the newest unacknowledged inputs (loss tolerance). */
    val inputRedundancy: Int = 3,
    /** Longest round trip prediction covers: the client keeps this much unacknowledged input for replays. */
    val maxPredictionMs: Int = 3000,
    val transport: NetTransportMode = NetTransportMode.AUTO,
    /** UDP port a direct host listens on and direct clients connect to by default. */
    val port: Int = 27_015,
    /** Who can find and join a platform (Steam) lobby the host creates. */
    val lobbyVisibility: LobbyVisibility = LobbyVisibility.FRIENDS_ONLY,
    /** Owner authority: the host refuses an owner's upload faster than this, in m/s. */
    val maxOwnerSpeed: Float = 80f,
    /** Owner authority: the host refuses an owner's upload that moved further than this in one update, in m. */
    val maxOwnerJump: Float = 10f,
    /**
     * Actions every client samples once per fixed step and sends to the host, which reads them per player
     * ([com.pafoid.skate.engine.net.session.NetInputs]). Every peer must list the same actions in the same order.
     */
    val netActions: List<String> = emptyList(),
) {
    init {
        require(snapshotRate in 1..tickRate && tickRate % snapshotRate == 0) { "tickRate must be a multiple of snapshotRate" }
        require(inputRedundancy in 1..32) { "inputRedundancy must be 1..32" }
        require(lagCompensationMs >= 0) { "lagCompensationMs must be >= 0" }
        require(maxPredictionMs >= 100) { "maxPredictionMs must be >= 100" }
        require(maxPlayers >= 1) { "maxPlayers must be >= 1" }
        require(interpolationDelayMs >= 0) { "interpolationDelayMs must be >= 0" }
        require(port in 1..65_535) { "port must be 1..65535" }
        require(maxOwnerSpeed > 0f) { "maxOwnerSpeed must be > 0" }
        require(maxOwnerJump > 0f) { "maxOwnerJump must be > 0" }
        require(netActions.size <= MAX_NET_ACTIONS) { "netActions: at most $MAX_NET_ACTIONS actions" }
    }

    val snapshotIntervalTicks: Int get() = tickRate / snapshotRate
    val interpolationDelayTicks: Double get() = interpolationDelayMs / 1000.0 * tickRate
    val maxPendingInputs: Int get() = maxPredictionMs * tickRate / 1000
}

internal object MessageType {
    const val HELLO = 1
    const val WELCOME = 2
    const val REJECT = 3
    const val SPAWN = 4
    const val DESPAWN = 5
    const val SNAPSHOT = 6
    const val SNAPSHOT_ACK = 7
    const val INPUT = 8
    const val EVENT = 9

    /** Client to host: poses of the owner-authority objects it owns (unreliable sequenced). */
    const val OWNER_STATE = 10

    /** Host to everyone: an object's new owner, with its pose and velocities (reliable). */
    const val OWNER_CHANGE = 11

    /** Host to an owner: an upload was refused, snap to this pose (reliable). */
    const val OWNER_CORRECTION = 12
}

/** The flags byte of a spawn message. */
internal object SpawnFlags {
    const val OWNER_AUTHORITY = 1

    /** The key is a scene object's guid: clients adopt their own copy instead of spawning. */
    const val ADOPTED = 2

    fun of(authority: NetAuthority, adopted: Boolean): Int =
        (if (authority == NetAuthority.OWNER) OWNER_AUTHORITY else 0) or (if (adopted) ADOPTED else 0)
}

/** Per-object change relative to a baseline: [mask] bit i set means field i changed by [deltas] (in set-bit order). */
class ObjectDelta(val netId: Int, val mask: Long, val deltas: IntArray)

/** Deterministic delta encoding of object states. Netids are written in ascending order by callers. */
object SnapshotCodec {
    /** Returns null when nothing changed. A null [baseline] encodes every field against zero. */
    fun delta(netId: Int, current: IntArray, baseline: IntArray?): ObjectDelta? {
        var mask = 0L
        var n = 0
        for (i in current.indices) {
            if (baseline == null || current[i] != baseline[i]) { mask = mask or (1L shl i); n++ }
        }
        if (mask == 0L) return null
        val d = IntArray(n)
        var k = 0
        for (i in current.indices) if (mask and (1L shl i) != 0L) d[k++] = current[i] - (baseline?.get(i) ?: 0)
        return ObjectDelta(netId, mask, d)
    }

    fun writeObject(w: NetWriter, d: ObjectDelta) {
        w.writeVarInt(d.netId)
        w.writeVarLong(d.mask)
        d.deltas.forEach { w.writeZigZag(it) }
    }

    fun readObject(r: NetReader, fieldCount: Int): ObjectDelta {
        val id = r.readVarInt()
        val mask = r.readVarLong()
        require(mask ushr fieldCount == 0L) { "Malformed delta mask" }
        val d = IntArray(JLong.bitCount(mask)) { r.readZigZag() }
        return ObjectDelta(id, mask, d)
    }

    /** Applies [d] on top of [baseline] (zeros if null) and returns the new state; [baseline] is not modified. */
    fun apply(d: ObjectDelta, baseline: IntArray?, fieldCount: Int): IntArray {
        val out = baseline?.copyOf() ?: IntArray(fieldCount)
        var k = 0
        for (i in 0 until fieldCount) if (d.mask and (1L shl i) != 0L) out[i] += d.deltas[k++]
        return out
    }

    fun encodedSize(d: ObjectDelta): Int = NetWriter(32).also { writeObject(it, d) }.size
}
