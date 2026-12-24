package com.pafoid.skate.engine.gameplay.combat

import com.pafoid.skate.engine.animation.CombatAnimation
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.characterAnimationOf
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.ai.AiState
import com.pafoid.skate.engine.getComponent

/** Whether [go] is dead. Clearing [HealthComponent.dead] brings it back. */
fun isCorpse(go: GameObject?): Boolean =
    go?.getComponent<HealthComponent>()?.dead == true || go?.getComponent<AiComponent>()?.state == AiState.DEAD

/** Null for a character that does not animate; added beside an [Animator] (as `LocomotionSystem` does). */
internal fun combatAnimationOf(go: GameObject): CharacterAnimationComponent? =
    go.getComponent<CharacterAnimationComponent>()?.takeIf { it.enabled }
        ?: go.getComponent<Animator>()?.let { characterAnimationOf(go) }

/** Its ragdoll goes limp; without one it plays [CombatAnimation.DEATH]. */
internal fun collapse(go: GameObject) {
    val ragdoll = go.getComponent<RagdollComponent>()?.takeIf { it.enabled }
    if (ragdoll != null) {
        ragdoll.state = RagdollState.RAGDOLL
        return
    }
    combatAnimationOf(go)?.let {
        it.setBool(CombatAnimation.AIM, false)
        it.request(CharacterMotion(DEATH_STATE, animation = CombatAnimation.DEATH))
    }
}

private const val DEATH_STATE = "DEATH"
