package com.pafoid.skate.engine.net

import org.joml.Vector3f
import kotlin.math.sqrt

/**
 * Who simulates a replicated object. [SERVER]: the host simulates it and everyone else interpolates it (or predicts
 * it with a [PredictionStep]). [OWNER]: the owning player simulates it with full physics and uploads its pose; the
 * host checks each upload ([OwnerChecks]) and everyone else interpolates it.
 */
enum class NetAuthority { SERVER, OWNER }

/**
 * Whether this peer simulates [ident]'s object with physics (dynamic body) or only shows it (kinematic proxy).
 * The host simulates server-authority objects and its own owner-authority ones; a client only its own
 * owner-authority ones.
 */
fun simulatesLocally(ident: NetworkIdentity, localId: Int, isHost: Boolean): Boolean = when (ident.authority) {
    NetAuthority.OWNER -> ident.ownerClientId == localId
    NetAuthority.SERVER -> isHost
}

/** One owner upload of an object: its replicated state and velocities. */
class OwnerState(
    val netId: Int,
    /** The last [OwnerCorrection] the owner applied; the host ignores uploads older than its newest correction. */
    val correction: Int,
    val state: IntArray,
    val linear: Vector3f,
    val angular: Vector3f,
)

/** Velocities at 1/1024 m/s (rad/s), zigzag varints: deterministic and compact. */
internal object OwnerCodec {
    private const val VELOCITY_SCALE = 1024f

    fun writeVector(w: NetWriter, v: Vector3f) {
        w.writeZigZag(Quantize.toInt(v.x, VELOCITY_SCALE))
        w.writeZigZag(Quantize.toInt(v.y, VELOCITY_SCALE))
        w.writeZigZag(Quantize.toInt(v.z, VELOCITY_SCALE))
    }

    fun readVector(r: NetReader): Vector3f = Vector3f(
        Quantize.toFloat(r.readZigZag(), VELOCITY_SCALE),
        Quantize.toFloat(r.readZigZag(), VELOCITY_SCALE),
        Quantize.toFloat(r.readZigZag(), VELOCITY_SCALE),
    )

    /** Pose and velocities, after the net id (and the correction number for uploads). */
    fun writeBody(w: NetWriter, state: IntArray, linear: Vector3f, angular: Vector3f) {
        state.forEach { w.writeZigZag(it) }
        writeVector(w, linear)
        writeVector(w, angular)
    }

    fun writeStates(w: NetWriter, states: List<OwnerState>) {
        w.writeVarInt(states.size)
        for (s in states) {
            w.writeVarInt(s.netId)
            w.writeVarInt(s.correction)
            writeBody(w, s.state, s.linear, s.angular)
        }
    }

    fun readStates(r: NetReader, fieldCount: Int): List<OwnerState> {
        val n = r.readVarInt()
        require(n in 0..MAX_STATES_PER_MESSAGE) { "Malformed owner state count" }
        return List(n) {
            val id = r.readVarInt()
            val correction = r.readVarInt()
            val state = IntArray(fieldCount) { r.readZigZag() }
            OwnerState(id, correction, state, readVector(r), readVector(r))
        }
    }

    /** Bytes of one object in an upload, at most: varints of 5 bytes. */
    fun maxSize(fieldCount: Int) = (2 + fieldCount + 6) * 5

    const val MAX_STATES_PER_MESSAGE = 64
}

/**
 * The host's checks on owner uploads ([NetConfig.maxOwnerSpeed], [NetConfig.maxOwnerJump]). An upload is refused
 * when its speed is above the limit, or when it moved further from the last accepted pose than a jump of
 * `maxOwnerJump` plus `maxOwnerSpeed` over the time the host waited beyond one upload interval (lost packets).
 */
class OwnerChecks(private val config: NetConfig, private val schema: ReplicationSchema) {
    /** The jump check reads the position from a [TransformReplicator] at the start of the schema. */
    private val hasPosition = schema.replicators.firstOrNull() === TransformReplicator

    /** Null when [next] is accepted after [previous] (null for the first upload), otherwise why it is refused. */
    fun refusal(previous: IntArray?, next: IntArray, linear: Vector3f, elapsedS: Float): String? {
        val speed = linear.length()
        if (!speed.isFinite() || speed > config.maxOwnerSpeed) {
            return "speed %.1f m/s above %.1f".format(speed, config.maxOwnerSpeed)
        }
        val distance = if (previous == null || !hasPosition) 0f else distance(previous, next)
        val interval = 1f / config.snapshotRate
        val limit = config.maxOwnerJump + config.maxOwnerSpeed * maxOf(0f, elapsedS - interval)
        return if (distance > limit) "moved %.1f m in one update, limit %.1f".format(distance, limit) else null
    }

    private fun distance(a: IntArray, b: IntArray): Float {
        val s = TransformReplicator.POS_SCALE
        val dx = (b[0] - a[0]) / s
        val dy = (b[1] - a[1]) / s
        val dz = (b[2] - a[2]) / s
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}

val NET_MAX_OWNER_SPEED_RANGE = 1f..1000f
val NET_MAX_OWNER_JUMP_RANGE = 0.5f..1000f

/** Clamped to [NET_MAX_OWNER_SPEED_RANGE]. */
fun NetConfig.withMaxOwnerSpeed(metersPerSecond: Float): NetConfig =
    copy(maxOwnerSpeed = metersPerSecond.coerceIn(NET_MAX_OWNER_SPEED_RANGE))

/** Clamped to [NET_MAX_OWNER_JUMP_RANGE]. */
fun NetConfig.withMaxOwnerJump(meters: Float): NetConfig =
    copy(maxOwnerJump = meters.coerceIn(NET_MAX_OWNER_JUMP_RANGE))

/** The host's record of an owner-authority object: the last accepted upload and the corrections it sent. */
internal class OwnerTrack(var owner: Int, state: IntArray, val linear: Vector3f, val angular: Vector3f) {
    var state: IntArray = state
        private set
    private var from = state
    private var shown = state
    var acceptedTick = 0
        private set
    var correction = 0
    var refused = 0

    fun accept(next: IntArray, tick: Int) {
        from = shown
        state = next
        acceptedTick = tick
    }

    /** Starts over at [pose], with nothing to blend from. */
    fun restart(pose: IntArray, tick: Int) {
        shown = pose
        accept(pose, tick)
    }

    /** The pose the host shows at [tick]: uploads come every [interval] ticks, so each one blends in over as many. */
    fun shownAt(tick: Int, interval: Int, schema: ReplicationSchema): IntArray {
        val t = (tick - acceptedTick + 1).toFloat() / interval
        shown = if (t >= 1f) state else schema.blend(from, state, t)
        return shown
    }
}
