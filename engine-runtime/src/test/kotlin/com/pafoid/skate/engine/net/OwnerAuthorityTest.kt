package com.pafoid.skate.engine.net

import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OwnerAuthorityTest {
    private val config = NetConfig()
    private val checks = OwnerChecks(config, ReplicationSchema())

    private fun at(x: Float): IntArray =
        IntArray(ReplicationSchema().fieldCount).also { it[0] = Quantize.toInt(x, TransformReplicator.POS_SCALE) }

    @Test
    fun OwnerCodec_GoldenBytesAndRoundTrip() {
        val state = OwnerState(3, 2, intArrayOf(1, -1), Vector3f(1f, 0f, 0f), Vector3f())
        val bytes = NetWriter(32).also { OwnerCodec.writeStates(it, listOf(state)) }.toByteArray()
        // count, net id, correction, state 1 and -1 (zigzag), linear x 1024 (0x80 0x10), then five zeros
        val golden = intArrayOf(0x01, 0x03, 0x02, 0x02, 0x01, 0x80, 0x10, 0, 0, 0, 0, 0)
            .map { it.toByte() }.toByteArray()
        assertContentEquals(golden, bytes)

        val back = OwnerCodec.readStates(NetReader(bytes), fieldCount = 2).single()
        assertEquals(3, back.netId)
        assertEquals(2, back.correction)
        assertContentEquals(intArrayOf(1, -1), back.state)
        assertEquals(Vector3f(1f, 0f, 0f), back.linear)
    }

    @Test
    fun OwnerCodec_RefusesAnAbsurdCount() {
        val bytes = NetWriter(8).also { it.writeVarInt(OwnerCodec.MAX_STATES_PER_MESSAGE + 1) }.toByteArray()
        assertTrue(runCatching { OwnerCodec.readStates(NetReader(bytes), 2) }.isFailure)
    }

    @Test
    fun OwnerChecks_SpeedAndJumpLimits() {
        assertNull(checks.refusal(null, at(0f), Vector3f(79f, 0f, 0f), 0f))
        assertNotNull(checks.refusal(null, at(0f), Vector3f(81f, 0f, 0f), 0f))
        assertNotNull(checks.refusal(null, at(0f), Vector3f(Float.NaN, 0f, 0f), 0f))

        assertNull(checks.refusal(at(0f), at(4f), Vector3f(), 0.05f)) // 80 m/s at 20 Hz
        assertNull(checks.refusal(at(0f), at(9.9f), Vector3f(), 0.05f))
        assertNotNull(checks.refusal(at(0f), at(10.5f), Vector3f(), 0.05f))
        assertNotNull(checks.refusal(at(0f), at(10.5f), Vector3f(), 0f), "bunched updates get no extra room")
    }

    @Test
    fun OwnerChecks_LostUpdatesWidenTheJumpLimitByTheMaxSpeed() {
        // half a second without an accepted update: 10 m + 80 m/s * (0.5 - 0.05) s = 46 m
        assertNull(checks.refusal(at(0f), at(45f), Vector3f(), 0.5f))
        assertNotNull(checks.refusal(at(0f), at(47f), Vector3f(), 0.5f))
    }

    @Test
    fun SimulatesLocally_FollowsAuthorityAndOwner() {
        val serverOwned = NetworkIdentity(ownerClientId = 2)
        val ownerOwned = NetworkIdentity(ownerClientId = 2, authority = NetAuthority.OWNER)
        assertTrue(simulatesLocally(serverOwned, localId = 0, isHost = true))
        assertFalse(simulatesLocally(serverOwned, localId = 2, isHost = false))
        assertFalse(simulatesLocally(ownerOwned, localId = 0, isHost = true))
        assertTrue(simulatesLocally(ownerOwned, localId = 2, isHost = false))
        assertFalse(simulatesLocally(ownerOwned, localId = 3, isHost = false))
    }

    @Test
    fun NetConfig_OwnerLimitsHaveDefaultsAndClampedEdits() {
        assertEquals(80f, config.maxOwnerSpeed)
        assertEquals(10f, config.maxOwnerJump)
        assertEquals(1000f, config.withMaxOwnerSpeed(5000f).maxOwnerSpeed)
        assertEquals(0.5f, config.withMaxOwnerJump(0f).maxOwnerJump)
        assertEquals(4, config.protocolVersion)
    }
}
