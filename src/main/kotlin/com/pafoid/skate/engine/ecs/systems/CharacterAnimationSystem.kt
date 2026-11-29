package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.getComponent
import kotlin.reflect.KClass

/**
 * Drives every character's [Animator] from its [CharacterAnimationComponent] (GPL-40 §2.2 step 10, GPL-40f): the
 * state requested this frame, the blend times and the float parameters the character's state systems wrote
 * ([CharacterAnimationDriver.apply]). Runs after the state systems ([PlayerMotionSystem], [LocomotionSystem]; a
 * game's own declares it runs before this one) and before [AnimationSystem] samples the animator.
 */
class CharacterAnimationSystem : System(priority = ExecutionPriority.DEFAULT) {

    override val runsAfter: List<KClass<out System>> get() = listOf(PlayerMotionSystem::class, LocomotionSystem::class)
    override val runsBefore: List<KClass<out System>> get() = listOf(IkSetupSystem::class, AnimationSystem::class)

    private val characters = query(CharacterAnimationComponent::class, topLevelOnly = true)

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        characters.forEach { go ->
            val animation = go.getComponent<CharacterAnimationComponent>()?.takeIf { it.enabled } ?: return@forEach
            CharacterAnimationDriver.apply(animation, go.getComponent<Animator>())
        }
    }
}
