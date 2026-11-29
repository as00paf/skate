package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.addComponent
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A component defined outside `engine/`, as a game defines one (GPL-40e). */
@Serializable
class GameComponentsTestProbe(var tuning: Float = 1f) : Component() {
    @Transient var live: Float = 0f
}

class GameComponentsTest {

    @Test
    fun aSerializerMadeBeforeTheGameRegisters_SavesAndLoadsTheGameComponent() {
        val serializer = Serializer() // the exported game makes its Engine (and serializer) before registering
        try {
            roundTrip(serializer)
        } finally {
            GameComponents.unregister(GameComponentsTestProbe::class)
        }
    }

    private fun roundTrip(serializer: Serializer) {
        GameComponents.register { GameComponentsTestProbe() }
        val version = GameComponents.version
        GameComponents.register { GameComponentsTestProbe() }
        assertEquals(version, GameComponents.version, "registering again changes nothing")

        val go = GameObject("Thing").addComponent(GameComponentsTestProbe(tuning = 3f).apply { live = 9f })
        val json = serializer.encode(listOf(go))
        val loaded = serializer.decode<List<GameObject>>(json).single()
        val probe = loaded.components.filterIsInstance<GameComponentsTestProbe>().single()

        assertEquals(3f, probe.tuning, "tuning saved")
        assertEquals(0f, probe.live, "runtime state not saved")
        assertTrue(GameComponents.isRegistered(GameComponentsTestProbe::class))
    }
}
