package com.pafoid.skate.engine.net

import kotlin.math.roundToInt

/** Most actions a project can send per player ([NetConfig.netActions]); keeps one input under 50 bytes. */
const val MAX_NET_ACTIONS = 32

/** Trimmed, without blanks or repeats, at most [MAX_NET_ACTIONS], in the given order. */
fun NetConfig.withNetActions(actions: List<String>): NetConfig =
    copy(netActions = actions.map(String::trim).filter(String::isNotEmpty).distinct().take(MAX_NET_ACTIONS))

/**
 * One fixed step of a player's sampled actions, in [NetConfig.netActions] order: [down] and [pressed] (first step
 * down) per action, and [values] (axes in -1..1, buttons 0 or 1).
 */
class NetActionFrame(val count: Int) {
    val down = BooleanArray(count)
    val pressed = BooleanArray(count)
    val values = FloatArray(count)

    init {
        require(count in 0..MAX_NET_ACTIONS) { "count must be 0..$MAX_NET_ACTIONS" }
    }

    fun clear() {
        down.fill(false)
        pressed.fill(false)
        values.fill(0f)
    }
}

/**
 * Input payload of a [NetActionFrame] (the replication input channel), deterministic:
 * `count:u8 down:bits pressed:bits analog:bits value:i8*`. Each bit set is `ceil(count / 8)` bytes, action i at bit
 * `i % 8` of byte `i / 8`. A value is quantized to 1/127; it is written only for actions whose analog bit is set,
 * that is, whose value is not what their down bit implies (127 when down, 0 when up), so plain buttons cost two bits.
 */
object NetInputCodec {
    private const val SCALE = 127f

    fun encode(frame: NetActionFrame): ByteArray {
        val n = frame.count
        val q = IntArray(n) { quantize(frame.values[it]) }
        val analog = BooleanArray(n) { q[it] != if (frame.down[it]) Q_ONE else 0 }
        val w = NetWriter(1 + 3 * bitBytes(n) + n)
        w.writeByte(n)
        writeBits(w, frame.down)
        writeBits(w, frame.pressed)
        writeBits(w, analog)
        for (i in 0 until n) if (analog[i]) w.writeByte(q[i] and BYTE_MASK)
        return w.toByteArray()
    }

    /**
     * Fills [into] from [payload]. Actions past the sender's count are cleared; extra ones the sender listed are
     * ignored (peers with different [NetConfig.netActions] still decode safely). False on a malformed payload.
     */
    fun decode(payload: ByteArray, into: NetActionFrame): Boolean {
        into.clear()
        return runCatching {
            val r = NetReader(payload)
            val n = r.readByte()
            require(n <= MAX_NET_ACTIONS)
            val down = readBits(r, n)
            val pressed = readBits(r, n)
            val analog = readBits(r, n)
            for (i in 0 until n) {
                val q = if (analog[i]) r.readByte().toByte().toInt() else if (down[i]) Q_ONE else 0
                if (i < into.count) {
                    into.down[i] = down[i]
                    into.pressed[i] = pressed[i]
                    into.values[i] = q / SCALE
                }
            }
        }.isSuccess.also { if (!it) into.clear() }
    }

    fun quantize(v: Float): Int = (v.coerceIn(-1f, 1f) * SCALE).roundToInt()

    private fun bitBytes(n: Int) = (n + BITS - 1) / BITS

    private fun writeBits(w: NetWriter, bits: BooleanArray) {
        for (b in 0 until bitBytes(bits.size)) {
            var v = 0
            for (k in 0 until BITS) {
                val i = b * BITS + k
                if (i < bits.size && bits[i]) v = v or (1 shl k)
            }
            w.writeByte(v)
        }
    }

    private fun readBits(r: NetReader, n: Int): BooleanArray {
        val out = BooleanArray(n)
        for (b in 0 until bitBytes(n)) {
            val v = r.readByte()
            for (k in 0 until BITS) {
                val i = b * BITS + k
                if (i < n) out[i] = v and (1 shl k) != 0
            }
        }
        return out
    }

    private const val BITS = 8
    private const val Q_ONE = 127
    private const val BYTE_MASK = 0xFF
}
