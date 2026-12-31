package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.swim.SwimState
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.getComponent

/** How a character on foot holds itself; [STAND] too in the air, in a traversal move, swimming and riding. */
enum class CharacterPosture { STAND, CROUCH, CRAWL, SLIDE, BALANCE }

/** What a character is doing now, read from its components. */
data class CharacterStatus(
    val traversal: TraversalState,
    val posture: CharacterPosture,
    val swim: SwimState,
    /** On the ground, on foot or riding; false in a traversal move and while swimming. */
    val grounded: Boolean,
) {
    companion object {
        /** Null for an object that neither walks, traverses nor swims. */
        fun of(go: GameObject): CharacterStatus? {
            val locomotion = go.getComponent<LocomotionComponent>()
            val traversal = go.getComponent<TraversalComponent>()
            val swim = go.getComponent<SwimComponent>()
            if (locomotion == null && traversal == null && swim == null) return null
            val rider = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled && it.mounted }
            val busy = traversal?.active == true || swim?.active == true
            val grounded = !busy && go.getComponent<GroundStateComponent>()?.let { standing(it, rider) } == true
            return CharacterStatus(
                traversal?.state ?: TraversalState.NONE,
                locomotion?.takeIf { grounded && rider == null }?.let(::postureOf) ?: CharacterPosture.STAND,
                swim?.state ?: SwimState.NONE,
                grounded,
            )
        }

        private fun standing(ground: GroundStateComponent, rider: MountRiderComponent?): Boolean =
            (rider == null && ground.isSettling) ||
                MountMath.grounded(ground.ground, rider != null, rider?.hoverHeight ?: 0f, ground.groundedDistance)

        private fun postureOf(c: LocomotionComponent): CharacterPosture = when (c.posture) {
            Posture.STAND -> if (c.balancing) CharacterPosture.BALANCE else CharacterPosture.STAND
            Posture.CROUCH -> CharacterPosture.CROUCH
            Posture.CRAWL -> CharacterPosture.CRAWL
            Posture.SLIDE -> CharacterPosture.SLIDE
        }
    }
}
