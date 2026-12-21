package com.pafoid.skate.engine.net

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Readout
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Quaternionf
import org.joml.Quaternionfc
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Marks a [GameObject] as network replicated. [netId] is allocated by the server and never reused; it and
 * [ownerClientId] are runtime state set when the server spawns the object, so scene files do not save them.
 * A scene object with a NetworkIdentity is adopted by every peer when the scene loads, matched by its guid.
 */
@Serializable
class NetworkIdentity(
    @Transient @Readout var netId: Int = 0,
    @Transient @Readout var ownerClientId: Int = SERVER_OWNER,
    /** Key the client's spawner uses to instantiate the matching prefab. */
    var prefabId: String = "",
    /** Who simulates it: the host ([NetAuthority.SERVER]) or its owner ([NetAuthority.OWNER], vehicles, ragdolls). */
    var authority: NetAuthority = NetAuthority.SERVER,
) : Component()

const val SERVER_OWNER = 0

/** Game-defined integer state replicated without interpolation (e.g. skate state enum, flags, score). */
@Serializable
class NetState(@Transient @Readout val values: IntArray = IntArray(NET_STATE_SIZE)) : Component()

const val NET_STATE_SIZE = 8

/** Converts a component's replicated fields to/from quantized ints so snapshots can be delta compressed generically. */
interface ComponentReplicator {
    val fieldCount: Int

    /** Writes the fields into [out] at [offset]; leaves them untouched if the object lacks the component. */
    fun capture(go: GameObject, out: IntArray, offset: Int)

    fun apply(go: GameObject, values: IntArray, offset: Int)

    /** Blends between two states; the default holds [a] until [t] reaches 1. */
    fun blend(a: IntArray, b: IntArray, t: Float, out: IntArray, offset: Int) {
        for (i in 0 until fieldCount) out[offset + i] = if (t >= 1f) b[offset + i] else a[offset + i]
    }
}

/**
 * Position 1/1024 m, orientation as a smallest-three quaternion (largest-component index, then the other three
 * components at 1/[QUAT_SCALE]; interpolated with slerp), scale 1/1024. All-zero fields decode to identity.
 */
object TransformReplicator : ComponentReplicator {
    const val POS_SCALE = 1024f

    /** Yaw grid the skater prediction step snaps to. Not the wire format any more (see [QUAT_SCALE]). */
    const val ROT_SCALE = 128f

    /** Smallest-three components are within ±1/√2; this step keeps the angle error under 0.01°. */
    const val QUAT_SCALE = 32_767f

    /** Field index, from the Transform's offset, of the largest-component index; the three components follow. */
    const val QUAT_FIELD = 3
    private const val SCALE_FIELD = 7

    override val fieldCount = 10

    override fun capture(go: GameObject, out: IntArray, offset: Int) {
        val t = go.getComponent<Transform>() ?: return
        out[offset] = Quantize.toInt(t.translation.x, POS_SCALE)
        out[offset + 1] = Quantize.toInt(t.translation.y, POS_SCALE)
        out[offset + 2] = Quantize.toInt(t.translation.z, POS_SCALE)
        encodeQuaternion(t.orientation, out, offset + QUAT_FIELD)
        out[offset + SCALE_FIELD] = Quantize.toInt(t.scale.x, POS_SCALE)
        out[offset + SCALE_FIELD + 1] = Quantize.toInt(t.scale.y, POS_SCALE)
        out[offset + SCALE_FIELD + 2] = Quantize.toInt(t.scale.z, POS_SCALE)
    }

    override fun apply(go: GameObject, values: IntArray, offset: Int) {
        val t = go.getComponent<Transform>() ?: return
        t.translation.set(position(values, offset), position(values, offset + 1), position(values, offset + 2))
        t.setOrientation(decodeQuaternion(values, offset + QUAT_FIELD, Quaternionf()))
        val s = offset + SCALE_FIELD
        t.scale.set(position(values, s), position(values, s + 1), position(values, s + 2))
    }

    override fun blend(a: IntArray, b: IntArray, t: Float, out: IntArray, offset: Int) {
        for (i in 0 until fieldCount) {
            if (i in QUAT_FIELD until SCALE_FIELD) continue
            val av = a[offset + i]
            out[offset + i] = av + Math.round((b[offset + i] - av) * t)
        }
        val q = offset + QUAT_FIELD
        when {
            t <= 0f -> System.arraycopy(a, q, out, q, 4)
            t >= 1f -> System.arraycopy(b, q, out, q, 4)
            else -> {
                val to = decodeQuaternion(b, q, Quaternionf())
                encodeQuaternion(decodeQuaternion(a, q, Quaternionf()).slerp(to, t), out, q)
            }
        }
    }

    private fun position(values: IntArray, at: Int) = Quantize.toFloat(values[at], POS_SCALE)

    /**
     * Writes [q] (normalized first) as four ints at [at]: the index of its largest component (0 = w, 1 = x, 2 = y,
     * 3 = z), then the other three in w, x, y, z order, quantized at [QUAT_SCALE]. The quaternion is negated when its
     * largest component is negative (same rotation), so that component is rebuilt as the positive root.
     */
    fun encodeQuaternion(q: Quaternionfc, out: IntArray, at: Int) {
        val len = sqrt(q.w() * q.w() + q.x() * q.x() + q.y() * q.y() + q.z() * q.z())
        val c = floatArrayOf(q.w(), q.x(), q.y(), q.z())
        if (len > 0f) for (i in 0..3) c[i] /= len else c[0] = 1f
        var largest = 0
        for (i in 1..3) if (abs(c[i]) > abs(c[largest])) largest = i
        val sign = if (c[largest] < 0f) -1f else 1f
        out[at] = largest
        var k = at + 1
        for (i in 0..3) if (i != largest) out[k++] = Quantize.toInt(c[i] * sign, QUAT_SCALE)
    }

    /** Reads the four ints [encodeQuaternion] wrote at [at] into [dest] and returns it. */
    fun decodeQuaternion(values: IntArray, at: Int, dest: Quaternionf): Quaternionf {
        val largest = values[at].coerceIn(0, 3)
        val c = FloatArray(4)
        var k = at + 1
        var sum = 0f
        for (i in 0..3) {
            if (i == largest) continue
            c[i] = Quantize.toFloat(values[k++], QUAT_SCALE)
            sum += c[i] * c[i]
        }
        c[largest] = sqrt(max(0f, 1f - sum))
        return dest.set(c[1], c[2], c[3], c[0]).normalize()
    }
}

object NetStateReplicator : ComponentReplicator {
    override val fieldCount = NET_STATE_SIZE

    override fun capture(go: GameObject, out: IntArray, offset: Int) {
        val s = go.getComponent<NetState>() ?: return
        System.arraycopy(s.values, 0, out, offset, fieldCount)
    }

    override fun apply(go: GameObject, values: IntArray, offset: Int) {
        val s = go.getComponent<NetState>() ?: return
        System.arraycopy(values, offset, s.values, 0, fieldCount)
    }
}

/** Ordered list of replicated components; every replicated object has the same flat field layout. */
class ReplicationSchema(val replicators: List<ComponentReplicator> = listOf(TransformReplicator, NetStateReplicator)) {
    val fieldCount: Int = replicators.sumOf { it.fieldCount }

    init { require(fieldCount in 1..63) { "Schema needs 1..63 fields (change mask is a Long), got $fieldCount" } }

    fun capture(go: GameObject): IntArray = capture(go, IntArray(fieldCount))

    /** Captures into [out] (fieldCount long, fields of missing components are left as they are) and returns it. */
    fun capture(go: GameObject, out: IntArray): IntArray {
        var off = 0
        for (r in replicators) { r.capture(go, out, off); off += r.fieldCount }
        return out
    }

    fun apply(go: GameObject, values: IntArray) {
        var off = 0
        for (r in replicators) { r.apply(go, values, off); off += r.fieldCount }
    }

    fun blend(a: IntArray, b: IntArray, t: Float): IntArray {
        val out = IntArray(fieldCount)
        var off = 0
        for (r in replicators) { r.blend(a, b, t, out, off); off += r.fieldCount }
        return out
    }
}
