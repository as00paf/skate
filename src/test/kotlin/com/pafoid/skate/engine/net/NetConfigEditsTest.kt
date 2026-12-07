package com.pafoid.skate.engine.net

import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.platform.LobbyVisibility
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** NET-08: project network settings are saved, always valid when edited, and the net components are addable. */
class NetConfigEditsTest {
    private val serializer = Serializer()

    @Test
    fun SnapshotRateChoices_AreTheTickRateDivisors() {
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 10, 12, 15, 20, 30, 60), snapshotRateChoices(60))
        assertEquals(listOf(1, 3, 9), snapshotRateChoices(9))
    }

    @Test
    fun TickRateChange_MovesTheSnapshotRateToTheNearestDivisorBelow() {
        assertEquals(NetConfig(tickRate = 50, snapshotRate = 10), NetConfig().withTickRate(50))
        assertEquals(NetConfig(tickRate = 120, snapshotRate = 20), NetConfig().withTickRate(120))
        assertEquals(NetConfig(tickRate = 11, snapshotRate = 11), NetConfig(tickRate = 60, snapshotRate = 60).withTickRate(11))
        assertEquals(NET_TICK_RATE_RANGE.first, NetConfig().withTickRate(0).tickRate)
        assertEquals(NET_TICK_RATE_RANGE.last, NetConfig().withTickRate(10_000).tickRate)
    }

    @Test
    fun SnapshotRate_SnapsToADivisorOfTheTickRate() {
        assertEquals(15, NetConfig().withSnapshotRate(16).snapshotRate)
        assertEquals(60, NetConfig().withSnapshotRate(500).snapshotRate)
        assertEquals(1, NetConfig().withSnapshotRate(0).snapshotRate)
    }

    @Test
    fun OtherEdits_AreClampedToTheirRanges() {
        val low = NetConfig().withInterpolationDelayMs(-5).withMaxPlayers(0).withLagCompensationMs(-1).withInputRedundancy(0).withMaxPredictionMs(0)
        assertEquals(NetConfig(interpolationDelayMs = 0, maxPlayers = 1, lagCompensationMs = 0, inputRedundancy = 1, maxPredictionMs = 100), low)
        val high = NetConfig().withInterpolationDelayMs(5000).withMaxPlayers(999).withLagCompensationMs(9999).withInputRedundancy(99).withMaxPredictionMs(99_999)
        assertEquals(NetConfig(interpolationDelayMs = 1000, maxPlayers = 64, lagCompensationMs = 1000, inputRedundancy = 32, maxPredictionMs = 10_000), high)
    }

    @Test
    fun NetConfig_RoundTripsWithoutTheEngineProtocolVersion() {
        val config = NetConfig().withTickRate(30).withMaxPlayers(4).withInterpolationDelayMs(150)
        val json = serializer.encode(config)

        assertFalse("protocolVersion" in json, json)
        assertEquals(config, serializer.decode<NetConfig>(json))
        assertEquals(NetConfig().protocolVersion, serializer.decode<NetConfig>("""{"protocolVersion": 1}""").protocolVersion)
    }

    @Test
    fun Port_IsClampedToUnprivilegedPorts() {
        assertEquals(NET_PORT_RANGE.first, NetConfig().withPort(80).port)
        assertEquals(NET_PORT_RANGE.last, NetConfig().withPort(70_000).port)
        assertEquals(40_000, NetConfig().withPort(40_000).port)
    }

    @Test
    fun ConnectionSettings_RoundTrip_AndOldFilesGetTheDefaults() {
        val config = NetConfig(transport = NetTransportMode.DIRECT, port = 40_000, lobbyVisibility = LobbyVisibility.PUBLIC)
        assertEquals(config, serializer.decode<NetConfig>(serializer.encode(config)))
        val old = serializer.decode<NetConfig>("""{"tickRate": 30, "snapshotRate": 10}""")
        assertEquals(NetConfig(tickRate = 30, snapshotRate = 10), old)
        assertEquals(NetTransportMode.AUTO, old.transport)
    }

    @Test
    fun NetSettings_IsTheDefaultConfigOfNewServersAndClients() {
        try {
            val custom = NetConfig().withTickRate(30)
            NetSettings.config = custom
            assertSame(custom, ReplicationServer(InMemoryNetwork().createTransport()).config)
            assertSame(custom, ReplicationClient(InMemoryNetwork().createTransport(), spawner = { _, _, _ -> GameObject("x") }).config)
        } finally {
            NetSettings.config = NetConfig()
        }
    }

    @Test
    fun NetComponents_AreRegisteredComponentTypes() {
        val go = GameObject("Replicated")
        listOf(ComponentType.NETWORK_IDENTITY, ComponentType.NET_STATE, ComponentType.LOOPBACK_PREDICTION).forEach { type ->
            val component = type.instantiate()!!
            assertEquals(type, component.type)
            assertTrue(type.addable)
            go.attachComponent(component)
            assertSame(component, go.getComponent(type))
        }
        assertTrue(go.getComponent<NetworkIdentity>() != null && go.getComponent<NetState>() != null)
    }
}
