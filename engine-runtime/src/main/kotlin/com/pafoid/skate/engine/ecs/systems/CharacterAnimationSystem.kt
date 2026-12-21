package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.getComponent
import kotlin.reflect.KClass

/** Runs after the state systems (a game's own declares it runs before this one) and before [AnimationSystem]. */
class CharacterAnimationSystem : System(priority = ExecutionPriority.DEFAULT) {

    override val runsAfter: List<KClass<out System>> get() = listOf(LocomotionSystem::class)
    override val runsBefore: List<KClass<out System>> get() = listOf(IkSetupSystem::class, AnimationSystem::class)

    private val characters = query(CharacterAnimationComponent::class, nesting = Nesting.OUTERMOST)

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        characters.forEach { go ->
            val animation = go.getComponent<CharacterAnimationComponent>()?.takeIf { it.enabled } ?: return@forEach
            CharacterAnimationDriver.apply(animation, go.getComponent<Animator>())
        }
    }
}
