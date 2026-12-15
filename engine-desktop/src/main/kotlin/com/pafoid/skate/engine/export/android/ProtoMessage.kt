package com.pafoid.skate.engine.export.android

import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * A protocol buffer message as raw fields, in their order, so an App Bundle's `.pb` files (aapt2's proto XML and
 * resource table, `BundleConfig.pb`) can be read and edited without the protobuf runtime or their schemas. Unknown
 * fields are kept as read. Only the wire types protobuf 3 writes are supported: varint, 64-bit, length-delimited and
 * 32-bit.
 */
internal class ProtoMessage(val fields: MutableList<Field> = mutableListOf()) {

    /** [varint] holds a varint field's value (and a fixed field's bits); [bytes] a length-delimited field's. */
    class Field(val number: Int, val wireType: Int, var varint: Long = 0, var bytes: ByteArray = EMPTY)

    fun has(number: Int) = fields.any { it.number == number }

    fun string(number: Int): String? = fields.lastOrNull { it.number == number && it.wireType == LENGTH }?.bytes?.decodeToString()

    fun strings(number: Int): List<String> = fields.filter { it.number == number && it.wireType == LENGTH }.map { it.bytes.decodeToString() }

    fun varint(number: Int): Long? = fields.lastOrNull { it.number == number && it.wireType == VARINT }?.varint

    fun message(number: Int): ProtoMessage? = fields.lastOrNull { it.number == number && it.wireType == LENGTH }?.let { parse(it.bytes) }

    fun messages(number: Int): List<ProtoMessage> = fields.filter { it.number == number && it.wireType == LENGTH }.map { parse(it.bytes) }

    /** Sets a length-delimited field in place of its first occurrence (dropping any later one), else appends it. */
    fun setBytes(number: Int, bytes: ByteArray) {
        val first = fields.indexOfFirst { it.number == number }
        if (first < 0) {
            fields += Field(number, LENGTH, bytes = bytes)
            return
        }
        fields[first] = Field(number, LENGTH, bytes = bytes)
        val keep = fields[first]
        fields.removeAll { it.number == number && it !== keep }
    }

    fun setString(number: Int, value: String) = setBytes(number, value.encodeToByteArray())

    fun setMessage(number: Int, message: ProtoMessage) = setBytes(number, message.encode())

    fun setVarint(number: Int, value: Long) {
        val first = fields.indexOfFirst { it.number == number }
        val field = Field(number, VARINT, varint = value)
        if (first < 0) {
            fields += field
            return
        }
        fields[first] = field
        fields.removeAll { it.number == number && it !== field }
    }

    fun addString(number: Int, value: String) {
        fields += Field(number, LENGTH, bytes = value.encodeToByteArray())
    }

    fun remove(number: Int) {
        fields.removeAll { it.number == number }
    }

    /**
     * Rewrites each length-delimited field [number] that [edit] changes; [edit] returns null to keep the field as read.
     */
    fun editMessages(number: Int, edit: (ProtoMessage) -> ProtoMessage?) {
        for (field in fields) {
            if (field.number != number || field.wireType != LENGTH) continue
            edit(parse(field.bytes))?.let { field.bytes = it.encode() }
        }
    }

    fun encode(): ByteArray {
        val out = ByteArrayOutputStream()
        for (field in fields) {
            writeVarint(out, (field.number.toLong() shl 3) or field.wireType.toLong())
            when (field.wireType) {
                VARINT -> writeVarint(out, field.varint)
                FIXED64 -> for (i in 0 until 8) out.write((field.varint ushr (8 * i)).toInt() and 0xFF)
                FIXED32 -> for (i in 0 until 4) out.write((field.varint ushr (8 * i)).toInt() and 0xFF)
                LENGTH -> {
                    writeVarint(out, field.bytes.size.toLong())
                    out.write(field.bytes)
                }
            }
        }
        return out.toByteArray()
    }

    companion object {
        const val VARINT = 0
        const val FIXED64 = 1
        const val LENGTH = 2
        const val FIXED32 = 5
        private val EMPTY = ByteArray(0)

        fun parse(bytes: ByteArray): ProtoMessage {
            val fields = mutableListOf<Field>()
            var p = 0
            fun varint(): Long {
                var result = 0L
                var shift = 0
                while (true) {
                    if (p >= bytes.size) throw IOException("truncated protobuf varint")
                    if (shift >= 64) throw IOException("protobuf varint too long")
                    val b = bytes[p++].toInt() and 0xFF
                    result = result or ((b and 0x7F).toLong() shl shift)
                    if (b < 0x80) return result
                    shift += 7
                }
            }
            fun fixed(size: Int): Long {
                if (p + size > bytes.size) throw IOException("truncated protobuf fixed field")
                var value = 0L
                for (i in 0 until size) value = value or ((bytes[p + i].toLong() and 0xFF) shl (8 * i))
                p += size
                return value
            }
            while (p < bytes.size) {
                val key = varint()
                val number = (key ushr 3).toInt()
                if (number <= 0) throw IOException("bad protobuf field number $number")
                fields += when (val wireType = (key and 7).toInt()) {
                    VARINT -> Field(number, wireType, varint = varint())
                    FIXED64 -> Field(number, wireType, varint = fixed(8))
                    FIXED32 -> Field(number, wireType, varint = fixed(4))
                    LENGTH -> {
                        val length = varint()
                        if (length < 0 || length > bytes.size - p) throw IOException("truncated protobuf field $number")
                        Field(number, wireType, bytes = bytes.copyOfRange(p, p + length.toInt())).also { p += length.toInt() }
                    }
                    else -> throw IOException("unsupported protobuf wire type $wireType (field $number)")
                }
            }
            return ProtoMessage(fields)
        }

        private fun writeVarint(out: ByteArrayOutputStream, value: Long) {
            var v = value
            while (v and 0x7FL.inv() != 0L) {
                out.write(((v and 0x7F) or 0x80).toInt())
                v = v ushr 7
            }
            out.write(v.toInt())
        }
    }
}
