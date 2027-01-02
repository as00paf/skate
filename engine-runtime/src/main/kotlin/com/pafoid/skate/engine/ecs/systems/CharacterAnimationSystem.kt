package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.getComponent
import kotlin.reflect.KClass

/** Runs after the state systems (a game's own declares it runs before this one) and before [AnimationSystem]. */
class CharacterAnimationSystem : System() {

    override val runsAfter: List<KClass<out System>> get() = listOf(LocomotionSystem::class)
    override val runsBefore: List<KClass<out System>> get() = listOf(IkSetupSystem::class, AnimationSystem::class)

    private val strides = ClipStrides()
    private val characters = query(CharacterAnimationComponent::class, nesting = Nesting.OUTERMOST)

    override fun init(scene: Scene) {
        super.init(scene)
        strides.clear()
    }

    override fun update(dt: Float) {
        characters.forEach { go ->
            val animation = go.getComponent<CharacterAnimationComponent>()?.takeIf { it.enabled } ?: return@forEach
            strides.fit(go)
            val animator = go.getComponent<Animator>()
            val played = animator?.currentAnimation
            CharacterAnimationDriver.apply(animation, animator)
            if (animator == null || animator.currentAnimation === played) return@forEach
            if (animation.eitherFoot) strides.lead(go, animator) else strides.stepIn(go, animator)
        }
    }
}
