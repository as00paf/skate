package com.pafoid.skate.engine.gameplay.combat

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CombatDamageableTest {
    private fun prop(broken: Boolean = false) =
        GameObject("Prop").addComponent(DestructibleComponent(broken = broken))

    @Test
    fun Damageable_IsTheNearestObjectWithHealthOrAnUnbrokenProp() {
        val prop = prop()
        val part = GameObject("Part").also { prop.addChild(it) }
        val character = GameObject("Hero").addComponent(HealthComponent()).also { it.addChild(prop) }

        assertEquals(prop, Combat.damageable(part, null))
        assertEquals(character, Combat.damageable(character, null))
        assertNull(Combat.damageable(GameObject("Wall"), null))
        assertNull(Combat.damageable(prop(broken = true), null))
        assertNull(Combat.damageable(null, null))
    }

    @Test
    fun Damageable_WhatTheAttackerCarriesIsNever() {
        val shield = prop()
        val attacker = GameObject("Hero").addComponent(HealthComponent()).also { it.addChild(shield) }

        assertNull(Combat.damageable(shield, attacker))
        assertNull(Combat.damageable(attacker, attacker))
        assertEquals(shield, Combat.damageable(shield, GameObject("Foe")))
    }
}
