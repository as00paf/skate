package com.pafoid.skate.engine.gameplay.combat

import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemStack

object DamageMath {
    const val MAX_RESISTANCE = 0.9f

    /** `resist.fire` = 0.3 resists 30 % of fire damage. */
    const val RESIST_PREFIX = "resist."

    /** Clamped to [0, [MAX_RESISTANCE]]. */
    fun resistance(type: String, resistances: Map<String, Float>, equipmentStats: Map<String, Float>): Float =
        ((resistances[type] ?: 0f) + (equipmentStats[RESIST_PREFIX + type] ?: 0f)).coerceIn(0f, MAX_RESISTANCE)

    /** Negative [base] counts as 0. */
    fun resolve(base: Float, type: String, resistances: Map<String, Float>, equipmentStats: Map<String, Float>): Float =
        base.coerceAtLeast(0f) * (1f - resistance(type, resistances, equipmentStats))

    /** Unknown items add nothing. */
    fun equipmentStats(equipped: Collection<ItemStack>, items: ItemDatabase): Map<String, Float> {
        val out = HashMap<String, Float>()
        for (stack in equipped) items[stack.itemId]?.stats?.forEach { (k, v) -> out[k] = (out[k] ?: 0f) + v }
        return out
    }
}
