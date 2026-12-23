package com.pafoid.skate.engine.gameplay.combat

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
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

    @Test
    fun IsCharacter_WithOrWithoutACharacterBody_AndWhatItCarries() {
        val signs = listOf(
            CharacterBody3D(), PlayerController(), AiComponent(), LocomotionComponent(), RagdollComponent(),
        )
        for (sign in signs) {
            val character = GameObject("Hero").addComponent(sign)
            val helmet = GameObject("Helmet").also(character::addChild)
            assertTrue(Combat.isCharacter(helmet), "$sign")
        }
        assertFalse(Combat.isCharacter(prop()))
        assertFalse(Combat.isCharacter(null))
    }
}
