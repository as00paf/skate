package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.ecs.systems.DebrisSystem
import com.pafoid.skate.engine.physics3d.destruction.DEBRIS_BUDGET_HIGH
import com.pafoid.skate.engine.physics3d.destruction.DEBRIS_BUDGET_LOW
import com.pafoid.skate.engine.physics3d.destruction.DEBRIS_BUDGET_MEDIUM

/**
 * Low 96, Medium 192, High and Ultra 256 live debris pieces. The quality is applied by name so the engine never
 * imports editor types.
 */
object DebrisSettings {
    @Volatile
    var maxActiveDebris: Int = DEBRIS_BUDGET_HIGH
        private set

    private var system: DebrisSystem? = null

    fun budgetFor(quality: String?): Int = when (quality?.uppercase()) {
        "LOW" -> DEBRIS_BUDGET_LOW
        "MEDIUM" -> DEBRIS_BUDGET_MEDIUM
        else -> DEBRIS_BUDGET_HIGH
    }

    fun applyQuality(quality: String?) {
        maxActiveDebris = budgetFor(quality)
        system?.maxActiveDebris = maxActiveDebris
    }

    fun attach(debris: DebrisSystem): DebrisSystem {
        system = debris
        debris.maxActiveDebris = maxActiveDebris
        return debris
    }

    /** The system is destroyed: forget it, if it is still the attached one. */
    fun detach(debris: DebrisSystem) {
        if (system === debris) system = null
    }
}
