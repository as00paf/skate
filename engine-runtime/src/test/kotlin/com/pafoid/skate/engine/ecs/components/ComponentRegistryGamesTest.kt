package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@Serializable
class RegistryGameProbe(var tuning: Float = 1f) : Component() {
    @Transient var live: Float = 0f
}

class ComponentRegistryGamesTest {

    @Test
    fun aSerializerMadeBeforeTheGameRegisters_SavesAndLoadsTheGameComponent() {
        val serializer = Serializer() // the exported game makes its Engine (and serializer) before registering
        try {
            roundTrip(serializer)
        } finally {
            ComponentRegistry.unregister(RegistryGameProbe::class)
        }
    }

    private fun roundTrip(serializer: Serializer) {
        ComponentRegistry.register { RegistryGameProbe() }
        val version = ComponentRegistry.version
        ComponentRegistry.register { RegistryGameProbe() }
        assertEquals(version, ComponentRegistry.version, "registering again changes nothing")

        val go = GameObject("Thing").addComponent(RegistryGameProbe(tuning = 3f).apply { live = 9f })
        val json = serializer.encode(listOf(go))
        val loaded = serializer.decode<List<GameObject>>(json).single()
        val probe = loaded.components.filterIsInstance<RegistryGameProbe>().single()

        assertEquals(3f, probe.tuning, "tuning saved")
        assertEquals(0f, probe.live, "runtime state not saved")
        assertTrue(ComponentRegistry.isRegistered(RegistryGameProbe::class))
    }
}
