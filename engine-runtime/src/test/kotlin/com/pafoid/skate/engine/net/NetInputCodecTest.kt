package com.pafoid.skate.engine.net

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NetInputCodecTest {
    private fun frame(vararg actions: Triple<Boolean, Boolean, Float>) = NetActionFrame(actions.size).also { f ->
        actions.forEachIndexed { i, (down, pressed, value) ->
            f.down[i] = down
            f.pressed[i] = pressed
            f.values[i] = value
        }
    }

    @Test
    fun Encode_GoldenBytes_ButtonsAreBitsAndOnlyAxesCarryAValue() {
        val f = frame(
            Triple(false, false, -0.25f), // axis: analog, -32
            Triple(true, true, 1f), // button pressed: bits only
            Triple(true, false, 1f), // button held: bits only
            Triple(false, false, 0f), // idle: nothing
        )
        val bytes = NetInputCodec.encode(f)
        // count, down 0b0110, pressed 0b0010, analog 0b0001, -32 as a byte
        assertContentEquals(byteArrayOf(4, 0b0110, 0b0010, 0b0001, (-32).toByte()), bytes)
        assertContentEquals(bytes, NetInputCodec.encode(f), "deterministic")
    }

    @Test
    fun Decode_RoundTripsWithinOneQuantizationStep() {
        val values = floatArrayOf(-1f, -0.33f, 0f, 0.004f, 0.5f, 0.99f, 1f, 2f)
        val f = NetActionFrame(values.size)
        values.forEachIndexed { i, v -> f.values[i] = v; f.down[i] = v > 0.5f; f.pressed[i] = i % 2 == 0 }
        val out = NetActionFrame(values.size)
        assertTrue(NetInputCodec.decode(NetInputCodec.encode(f), out))
        values.forEachIndexed { i, v ->
            assertEquals(v.coerceIn(-1f, 1f), out.values[i], 0.5f / 127f + 1e-6f)
            assertEquals(f.down[i], out.down[i])
            assertEquals(f.pressed[i], out.pressed[i])
        }
    }

    @Test
    fun Encode_ThirtyTwoActionsFitTheInputChannel() {
        val f = NetActionFrame(MAX_NET_ACTIONS).also { it.values.fill(-0.25f) }
        val bytes = NetInputCodec.encode(f)
        assertEquals(1 + 3 * 4 + MAX_NET_ACTIONS, bytes.size)
        assertTrue(bytes.size <= InputCodec.MAX_INPUT_PAYLOAD)
        assertFailsWith<IllegalArgumentException> { NetActionFrame(MAX_NET_ACTIONS + 1) }
    }

    @Test
    fun Decode_DifferentActionCountsAndMalformedPayloads() {
        val sender = frame(Triple(true, true, 1f), Triple(false, false, 0.5f), Triple(true, false, 1f))
        val fewer = NetActionFrame(2)
        assertTrue(NetInputCodec.decode(NetInputCodec.encode(sender), fewer))
        assertTrue(fewer.down[0] && fewer.pressed[0])
        assertEquals(64f / 127f, fewer.values[1], 1e-6f)

        val more = NetActionFrame(4).also { it.down[3] = true }
        assertTrue(NetInputCodec.decode(NetInputCodec.encode(sender), more))
        assertTrue(more.down[2])
        assertFalse(more.down[3], "an action the sender did not list is neutral")

        val truncated = NetInputCodec.encode(sender).copyOf(3)
        assertFalse(NetInputCodec.decode(truncated, more))
        assertFalse(more.down.any { it }, "a malformed payload leaves the frame neutral")
        assertFalse(NetInputCodec.decode(byteArrayOf(99), more))
    }

    @Test
    fun NetActions_AreSavedAndEditsCleanThem() {
        val config = NetConfig().withNetActions(listOf(" cb.steer ", "", "cb.throw", "cb.steer") + List(40) { "a$it" })
        assertEquals(listOf("cb.steer", "cb.throw"), config.netActions.take(2))
        assertEquals(MAX_NET_ACTIONS, config.netActions.size)
        val json = Json { ignoreUnknownKeys = true }
        val saved = json.encodeToString(NetConfig.serializer(), config)
        assertEquals(config, json.decodeFromString(NetConfig.serializer(), saved))
        assertEquals(emptyList(), json.decodeFromString(NetConfig.serializer(), "{}").netActions)
        assertFailsWith<IllegalArgumentException> { NetConfig(netActions = List(MAX_NET_ACTIONS + 1) { "a$it" }) }
    }
}
