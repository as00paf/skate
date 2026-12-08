package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.ecs.systems.DebrisSystem
import com.pafoid.skate.engine.physics3d.destruction.DEBRIS_BUDGET_HIGH
import com.pafoid.skate.engine.physics3d.destruction.DEBRIS_BUDGET_LOW
import com.pafoid.skate.engine.physics3d.destruction.DEBRIS_BUDGET_MEDIUM

/**
 * The live debris piece budget from the graphics quality (PHY-29 §7.1, ECS-41): Low 96, Medium 192, High and Ultra 256.
 * The editor's graphics settings and the exported game apply the quality by name, so the engine never imports editor
 * types; the engine's [DebrisSystem] ([attach]) follows each change at once.
 */
object DebrisSettings {
    @Volatile
    var maxActiveDebris: Int = DEBRIS_BUDGET_HIGH
        private set

    private var system: DebrisSystem? = null

    /** The budget for a quality preset name (LOW, MEDIUM, HIGH, ULTRA; anything else: High's). */
    fun budgetFor(quality: String?): Int = when (quality?.uppercase()) {
        "LOW" -> DEBRIS_BUDGET_LOW
        "MEDIUM" -> DEBRIS_BUDGET_MEDIUM
        else -> DEBRIS_BUDGET_HIGH
    }

    fun applyQuality(quality: String?) {
        maxActiveDebris = budgetFor(quality)
        system?.maxActiveDebris = maxActiveDebris
    }

    /** Makes [debris] follow the quality from now on, starting with the current budget. */
    fun attach(debris: DebrisSystem): DebrisSystem {
        system = debris
        debris.maxActiveDebris = maxActiveDebris
        return debris
    }
}
