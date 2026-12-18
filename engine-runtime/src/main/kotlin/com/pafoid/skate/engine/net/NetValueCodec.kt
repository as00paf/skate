package com.pafoid.skate.engine.net

/**
 * Script values on the wire: null, Boolean, Int, Long, Float, Double, String, and lists or string-keyed maps of those
 * (Byte and Short are sent as Int). The bytes depend only on the value: fixed type tags, varints, map keys in sorted
 * order. Decoding gives back the same types (any [List] comes back as a list, any [Map] as a map).
 */
object NetValueCodec {
    const val MAX_DEPTH = 16

    fun encode(value: Any?): ByteArray = NetWriter(32).also { write(it, value) }.toByteArray()

    fun decode(bytes: ByteArray): Any? {
        val r = NetReader(bytes)
        return read(r).also { require(r.remaining == 0) { "Malformed value: ${r.remaining} trailing bytes" } }
    }

    /** Throws [IllegalArgumentException] for a type it cannot send, a non-string key or nesting past [MAX_DEPTH]. */
    fun write(w: NetWriter, value: Any?) = write(w, value, 0)

    fun read(r: NetReader): Any? = read(r, 0)

    /** Why [value] cannot be sent, or null when it can and is at most [maxBytes] long. */
    fun refusal(value: Any?, maxBytes: Int = MAX_MESSAGE_PAYLOAD): String? {
        val size = try {
            encode(value).size
        } catch (e: IllegalArgumentException) {
            return e.message
        }
        return if (size > maxBytes) "value is $size bytes, more than $maxBytes" else null
    }

    private fun write(w: NetWriter, value: Any?, depth: Int) {
        require(depth <= MAX_DEPTH) { "value nests deeper than $MAX_DEPTH" }
        when (value) {
            null -> w.writeByte(TAG_NULL)
            is Boolean -> w.writeByte(if (value) TAG_TRUE else TAG_FALSE)
            is Int, is Short, is Byte -> { w.writeByte(TAG_INT); w.writeZigZag((value as Number).toInt()) }
            is Long -> { w.writeByte(TAG_LONG); w.writeVarLong((value shl 1) xor (value shr 63)) }
            is Float -> { w.writeByte(TAG_FLOAT); w.writeFloat(value) }
            is Double -> {
                val bits = value.toRawBits()
                w.writeByte(TAG_DOUBLE); w.writeInt(bits.toInt()); w.writeInt((bits ushr 32).toInt())
            }
            is String -> { w.writeByte(TAG_STRING); w.writeString(value) }
            is List<*> -> {
                w.writeByte(TAG_LIST); w.writeVarInt(value.size)
                value.forEach { write(w, it, depth + 1) }
            }
            is Map<*, *> -> writeMap(w, value, depth)
            else -> throw IllegalArgumentException("${value::class.simpleName} values cannot be sent")
        }
    }

    private fun writeMap(w: NetWriter, map: Map<*, *>, depth: Int) {
        val keys = map.keys.map { it as? String ?: throw IllegalArgumentException("map keys must be strings, got $it") }
        w.writeByte(TAG_MAP); w.writeVarInt(keys.size)
        for (key in keys.sorted()) {
            w.writeString(key)
            write(w, map[key], depth + 1)
        }
    }

    private fun read(r: NetReader, depth: Int): Any? {
        require(depth <= MAX_DEPTH) { "Malformed value: nests deeper than $MAX_DEPTH" }
        return when (val tag = r.readByte()) {
            TAG_NULL -> null
            TAG_FALSE -> false
            TAG_TRUE -> true
            TAG_INT -> r.readZigZag()
            TAG_LONG -> r.readVarLong().let { (it ushr 1) xor -(it and 1) }
            TAG_FLOAT -> r.readFloat()
            TAG_DOUBLE -> Double.fromBits((r.readInt().toLong() and LOW_32) or (r.readInt().toLong() shl 32))
            TAG_STRING -> r.readString()
            TAG_LIST -> List(count(r)) { read(r, depth + 1) }
            TAG_MAP -> LinkedHashMap<String, Any?>().also { m ->
                repeat(count(r)) { m[r.readString()] = read(r, depth + 1) }
            }
            else -> throw IllegalArgumentException("Malformed value: tag $tag")
        }
    }

    /** Every element takes at least one byte, so a count past the remaining bytes is malformed (no huge allocation). */
    private fun count(r: NetReader): Int =
        r.readVarInt().also { require(it in 0..r.remaining) { "Malformed value: count $it" } }
}

private const val TAG_NULL = 0
private const val TAG_FALSE = 1
private const val TAG_TRUE = 2
private const val TAG_INT = 3
private const val TAG_LONG = 4
private const val TAG_FLOAT = 5
private const val TAG_DOUBLE = 6
private const val TAG_STRING = 7
private const val TAG_LIST = 8
private const val TAG_MAP = 9
private const val LOW_32 = 0xFFFF_FFFFL
