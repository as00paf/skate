package com.pafoid.skate.engine.gameplay.stats

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.getComponent

/**
 * Stats the engine reads as multipliers. An object opts in by declaring one with base 1 in its [StatsComponent]. They
 * are not replicated: in an online game the host and the clients would disagree, so use them in offline play only.
 */
object BuiltInStats {
    /** On-foot speed, walking and running. */
    const val MOVE_SPEED = "moveSpeed"

    /** Height of a jump. */
    const val JUMP_HEIGHT = "jumpHeight"

    /** Damage of the object's attacks and weapons, their blasts and fires included. */
    const val ATTACK_DAMAGE = "attackDamage"

    /** Health when full; the share of it that is left stays the same when it changes. */
    const val MAX_HEALTH = "maxHealth"

    /** The value of [stat] on [owner], never negative; 1 when it does not declare it or the value is not finite. */
    fun factor(owner: GameObject?, stat: String): Float {
        val set = owner?.getComponent<StatsComponent>()?.takeIf { it.enabled }?.set
        if (set == null || stat !in set.names) return 1f
        return set.value(stat).takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 1f
    }
}
