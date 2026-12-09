package com.pafoid.skate.engine.gameplay.combat

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext

/** How an attack finds what it hits (GPL-24 §4.3). */
enum class AttackKind {
    /** A capsule swept along the swing; the first damageable thing it meets. */
    MELEE,

    /** A ray; the first thing it meets, when that thing can be damaged (a wall blocks the shot). */
    RANGED,

    /** Everything inside a sphere, the damage falling off linearly to 0 at its edge. */
    AREA,
}

/** Pure parts of combat (GPL-24 §4.3, GPL-28): damage falloff and who takes a hit. */
object Combat {
    /** The combat action preset: [MELEE] (G), [RANGED] (H) and [AREA] (V). */
    const val PRESET = "combat"
    const val MELEE = "combat.melee"
    const val RANGED = "combat.ranged"
    const val AREA = "combat.area"

    /** How far an attack of [kind] is heard by AIs (m), unless its component says otherwise: a shot, a swing, a blast. */
    fun loudness(kind: AttackKind): Float = when (kind) {
        AttackKind.RANGED -> 30f
        AttackKind.MELEE -> 5f
        AttackKind.AREA -> 15f
    }

    /** Damage of an area attack at [distance] from its centre: [damage] at the centre, 0 at [radius] and beyond. */
    fun falloff(damage: Float, distance: Float, radius: Float): Float {
        if (radius <= 0f) return 0f
        return damage * (1f - distance / radius).coerceIn(0f, 1f)
    }

    /**
     * What takes a hit on [hit] (a collider's object): the object itself or its nearest ancestor with a
     * [HealthComponent], or null. Never [attacker] (an attack does not hurt whoever made it).
     */
    fun damageable(hit: GameObject?, attacker: GameObject?): GameObject? {
        var go = hit
        while (go != null) {
            if (go === attacker) return null
            if (go.getComponent<HealthComponent>() != null) return go
            go = go.parent
        }
        return null
    }

    /** Adds the three attack actions to [map] when they are missing (an action preset, INP-10). */
    fun bindDefaults(map: ActionMap) {
        listOf(MELEE to 'G', RANGED to 'H', AREA to 'V').forEach { (id, key) ->
            if (map.definition(id) == null) {
                map.define(ActionDefinition(id, InputContext.GAMEPLAY, "Combat", defaults = listOf(ActionBinding.Key(key.code))))
            }
        }
    }

    /** Registers [bindDefaults] as the [PRESET] action preset (every game). */
    fun register() = ActionPresets.register(PRESET, ::bindDefaults)
}
