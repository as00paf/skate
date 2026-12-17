package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.ecs.systems.DebrisSystem
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DebrisSettingsTest {
    @AfterEach
    fun reset() = DebrisSettings.applyQuality("HIGH")

    @Test
    fun Budget_PerQuality() {
        assertEquals(96, DebrisSettings.budgetFor("LOW"))
        assertEquals(192, DebrisSettings.budgetFor("Medium"))
        assertEquals(256, DebrisSettings.budgetFor("HIGH"))
        assertEquals(256, DebrisSettings.budgetFor("ULTRA"))
        assertEquals(256, DebrisSettings.budgetFor(null))
    }

    @Test
    fun AttachedSystem_StartsWithTheCurrentBudget_AndFollowsChanges() {
        DebrisSettings.applyQuality("MEDIUM")
        val debris = DebrisSettings.attach(DebrisSystem())
        assertEquals(192, debris.maxActiveDebris)

        DebrisSettings.applyQuality("LOW")

        assertEquals(96, debris.maxActiveDebris)
        assertEquals(96, DebrisSettings.maxActiveDebris)
    }
}
