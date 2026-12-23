package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.combat.isCorpse
import com.pafoid.skate.engine.requireComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DeathSystemTest {
    private val events = EventSystem()
    private val scene = Scene("Level").also { it.isRunning = true }

    init {
        HealthSystem(events).init(scene)
        DeathSystem(events).init(scene)
    }

    private fun mortal(name: String) = GameObject(name).addComponent(Transform())
        .addComponent(HealthComponent(max = 10f)).addComponent(RagdollComponent()).also { scene.addChild(it) }

    private fun kill(go: GameObject) = events.publish(HitEvent(null, go, 50f))

    private val GameObject.ragdoll get() = requireComponent<RagdollComponent>().state

    @Test
    fun DeadPlayer_GoesLimp_AnAiWaitsForItsBrain_AndAPropIsLeftAlone() {
        val player = mortal("Player").addComponent(PlayerController())
        val enemy = mortal("Enemy").addComponent(PlayerController()).addComponent(AiComponent())
        val prop = mortal("Prop")
        listOf(player, enemy, prop).forEach(::kill)
        assertEquals(RagdollState.RAGDOLL, player.ragdoll)
        assertEquals(RagdollState.ANIMATED, enemy.ragdoll)
        assertEquals(RagdollState.ANIMATED, prop.ragdoll)
    }

    @Test
    fun DeadPlayerWithoutARagdoll_PlaysItsDeath() {
        val animation = CharacterAnimationComponent()
        val player = mortal("Player").addComponent(PlayerController()).addComponent(animation)
        player.requireComponent<RagdollComponent>().enabled = false
        kill(player)
        assertEquals("DEATH", animation.requestedState)
    }

    @Test
    fun Corpse_IsOneUntilItsHealthSaysOtherwise() {
        val player = mortal("Player")
        assertFalse(isCorpse(player) || isCorpse(null))
        kill(player)
        assertTrue(isCorpse(player))
        player.requireComponent<HealthComponent>().dead = false
        assertFalse(isCorpse(player))
    }
}
