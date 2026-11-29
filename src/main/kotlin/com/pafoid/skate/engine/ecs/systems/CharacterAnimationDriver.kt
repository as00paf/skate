package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.gameplay.WritesAnimationParameters
import com.pafoid.skate.engine.getComponent

/**
 * How a character's [CharacterAnimationComponent] reaches its [Animator] each frame (GPL-06, GPL-40f), the work of
 * [CharacterAnimationSystem]. With a controller, a request (bool parameter) goes out when the state changes, and the
 * controller's transitions blend to it.
 * - **Blend times:** the component's [CharacterAnimationComponent.blendTimes] override the controller's fade times.
 *   Without a controller they set the crossfade of the clip.
 * - **Parameters:** everything the character wrote this frame (floats such as speed and air time, bools, triggers)
 *   is copied every frame, declared by the controller or not.
 */
object CharacterAnimationDriver {

    /**
     * The parameters the character owning [animator] writes every frame (GPL-31), for the Animator window's
     * "Written by the character" suggestions: a component that [WritesAnimationParameters] (the skater's state,
     * GPL-40e), else the [PlayerController]'s behavior. Empty when neither is on the same object.
     */
    fun writtenParameters(animator: Animator?): List<ParameterDef> {
        val go = animator?.gameObject ?: return emptyList()
        go.components.firstNotNullOfOrNull { it as? WritesAnimationParameters }?.let { return it.animationParameters }
        return go.getComponent<PlayerController>()?.behavior?.animationParameters ?: emptyList()
    }

    /**
     * Applies [animation]'s pending request to [animator] (null: nothing to drive, the state is still remembered) and
     * clears it. Getting on or off a mount swaps clip sets even when the state name stays the same (on-foot IDLE ->
     * riding IDLE), so a mount change always re-requests. Does nothing without a pending request.
     */
    fun apply(animation: CharacterAnimationComponent, animator: Animator?) {
        if (!animation.pending) return
        animation.pending = false
        if (animator != null) {
            val blendTimes = animation.blendTimes
            animator.stateMachine?.let { machine ->
                if (machine.blendOverrides != blendTimes) {
                    machine.blendOverrides.clear()
                    machine.blendOverrides.putAll(blendTimes)
                }
            }
            if (animation.requestedState != animation.state || animation.remount) {
                animation.clip?.let { clip -> animator.play(clip, blendTimes[clip] ?: CharacterAnimationComponent.DEFAULT_BLEND) }
            }
            animator.parameters?.let(animation.parameters::copyTo)
        }
        animation.state = animation.requestedState
        animation.remount = false
    }
}
