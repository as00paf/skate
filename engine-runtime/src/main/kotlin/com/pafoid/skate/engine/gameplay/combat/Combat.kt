package com.pafoid.skate.engine.gameplay.combat

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext

enum class AttackKind {
    /** The first damageable thing a capsule swept along the swing meets. */
    MELEE,

    /** The first thing a ray meets, when it can be damaged (a wall blocks the shot). */
    RANGED,

    /** Damage falls off linearly to 0 at the sphere's edge. */
    AREA,
}

object Combat {
    const val PRESET = "combat"
    const val MELEE = "combat.melee"
    const val RANGED = "combat.ranged"
    const val AREA = "combat.area"

    /** Metres AIs hear it from, unless its component says otherwise. */
    fun loudness(kind: AttackKind): Float = when (kind) {
        AttackKind.RANGED -> 30f
        AttackKind.MELEE -> 5f
        AttackKind.AREA -> 15f
    }

    fun falloff(damage: Float, distance: Float, radius: Float): Float {
        if (radius <= 0f) return 0f
        return damage * (1f - distance / radius).coerceIn(0f, 1f)
    }

    /**
     * The hit object or its nearest ancestor with a [HealthComponent] or an unbroken [DestructibleComponent]; never
     * [attacker] nor anything it carries.
     */
    fun damageable(hit: GameObject?, attacker: GameObject?): GameObject? {
        val chain = generateSequence(hit) { it.parent }
        return if (attacker != null && chain.any { it === attacker }) null else chain.firstOrNull(::takesDamage)
    }

    private fun takesDamage(go: GameObject): Boolean = go.getComponent<HealthComponent>() != null ||
        go.getComponent<DestructibleComponent>()?.let { it.enabled && !it.broken } == true

    /** Whether [go] is a character, with or without a character body, or a part of one. */
    fun isCharacter(go: GameObject?): Boolean = generateSequence(go) { it.parent }.any(::actsAsCharacter)

    private fun actsAsCharacter(go: GameObject): Boolean = go.components.any {
        it is CharacterBody3D || it is RagdollComponent || it is PlayerController || it is LocomotionComponent ||
            it is AiComponent
    }

    fun bindDefaults(map: ActionMap) {
        listOf(MELEE to 'G', RANGED to 'H', AREA to 'V').forEach { (id, key) ->
            if (map.definition(id) == null) {
                map.define(ActionDefinition(id, InputContext.GAMEPLAY, "Combat", defaults = listOf(ActionBinding.Key(key.code))))
            }
        }
    }

    fun register() = ActionPresets.register(PRESET, ::bindDefaults)
}
