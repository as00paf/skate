package com.pafoid.skate.engine.net

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class NetValueCodecTest {
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    @Test
    fun NetValueCodec_GoldenBytes() {
        assertEquals("00", hex(NetValueCodec.encode(null)))
        assertEquals("0102", hex(NetValueCodec.encode(false) + NetValueCodec.encode(true)))
        assertEquals("0303", hex(NetValueCodec.encode(-2)))
        assertEquals("0480808080 20".replace(" ", ""), hex(NetValueCodec.encode(1L shl 32)))
        assertEquals("050000803f", hex(NetValueCodec.encode(1f)))
        assertEquals("06000000000000f03f", hex(NetValueCodec.encode(1.0)))
        assertEquals("07026869", hex(NetValueCodec.encode("hi")))
        assertEquals("0802030201", hex(NetValueCodec.encode(listOf(1, false))))
        assertEquals("09020161030201620302", hex(NetValueCodec.encode(mapOf("b" to 1, "a" to 1))))
    }

    @Test
    fun NetValueCodec_MapKeyOrderDoesNotChangeTheBytes() {
        val a = linkedMapOf("z" to 1, "a" to listOf("x", mapOf("q" to 2.5, "p" to null)))
        val b = linkedMapOf("a" to listOf("x", mapOf("p" to null, "q" to 2.5)), "z" to 1)
        assertContentEquals(NetValueCodec.encode(a), NetValueCodec.encode(b))
    }

    @Test
    fun NetValueCodec_RoundTripKeepsTypes() {
        val value = mapOf(
            "i" to 7, "l" to -5_000_000_000L, "f" to 1.5f, "d" to -0.25, "s" to "été", "n" to null,
            "list" to listOf(true, 3, listOf<Any?>()), "map" to mapOf("k" to "v"),
        )
        assertEquals(value, NetValueCodec.decode(NetValueCodec.encode(value)))
        assertEquals(3, NetValueCodec.decode(NetValueCodec.encode(3.toShort())))
        assertEquals(Long.MIN_VALUE, NetValueCodec.decode(NetValueCodec.encode(Long.MIN_VALUE)))
        assertEquals(Int.MIN_VALUE, NetValueCodec.decode(NetValueCodec.encode(Int.MIN_VALUE)))
    }

    @Test
    fun NetValueCodec_RefusesWhatItCannotSend() {
        assertNotNull(NetValueCodec.refusal(Any()))
        assertNotNull(NetValueCodec.refusal(mapOf(1 to "a")))
        var deep: Any? = 1
        repeat(NetValueCodec.MAX_DEPTH + 1) { deep = listOf(deep) }
        assertNotNull(NetValueCodec.refusal(deep))
        assertNotNull(NetValueCodec.refusal("x".repeat(MAX_MESSAGE_PAYLOAD)))
        assertNull(NetValueCodec.refusal(mapOf("ok" to listOf(1, 2))))
    }

    @Test
    fun NetValueCodec_MalformedBytesAreRefused() {
        assertFailsWith<IllegalArgumentException> { NetValueCodec.decode(byteArrayOf(42)) }
        assertFailsWith<IllegalArgumentException> { NetValueCodec.decode(byteArrayOf(8, 0x7f)) }
        assertFailsWith<IllegalArgumentException> { NetValueCodec.decode(byteArrayOf(0, 0)) }
    }
}
