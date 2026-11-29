package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.graph.AnimParameters
import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.gameplay.CharacterBehavior
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.gameplay.WritesAnimationParameters
import com.pafoid.skate.engine.getComponent

/**
 * How a [CharacterBehavior]'s motion reaches the [Animator] each frame (GPL-06). With a controller, a request (bool
 * parameter) goes out when the state changes, and the controller's transitions blend to it.
 * - **Blend times:** the behavior's [CharacterBehavior.animationBlendTimes] override the controller's fade times.
 *   Without a controller they set the crossfade of the clip.
 * - **Parameters:** the behavior writes its per-frame values (speed, air time...) every frame.
 */
object CharacterAnimationDriver {

    /** Crossfade used when a behavior names no blend time for a clip (single-clip playback only). */
    const val DEFAULT_BLEND = 0.2f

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
     * Applies [motion] from [behavior] (null: on-foot locomotion, which has no blend times or parameters) to [animator]
     * given the [previousState] the animator was last driven with, and returns the state to remember. Mounting or
     * dismounting swaps clip sets even when the state name stays the same (on-foot IDLE -> riding IDLE), so a mount
     * change always re-requests.
     */
    fun drive(behavior: CharacterBehavior?, motion: CharacterMotion, previousState: String, animator: Animator?): String =
        drive(behavior?.animationBlendTimes ?: emptyMap(), behavior?.let { b -> b::writeAnimationParameters }, motion, previousState, animator)

    /**
     * The same for a character driven by a system (GPL-40e): [blendTimes] override the fade times and
     * [writeParameters] (null: none) writes the per-frame values after the request.
     */
    fun drive(
        blendTimes: Map<String, Float>,
        writeParameters: ((AnimParameters) -> Unit)?,
        motion: CharacterMotion,
        previousState: String,
        animator: Animator?,
    ): String {
        if (animator == null) return motion.state
        animator.stateMachine?.let { machine ->
            if (machine.blendOverrides != blendTimes) {
                machine.blendOverrides.clear()
                machine.blendOverrides.putAll(blendTimes)
            }
        }
        if (motion.state != previousState || motion.mount != MountRequest.NONE) {
            motion.animation?.let { clip -> animator.play(clip, blendTimes[clip] ?: DEFAULT_BLEND) }
        }
        if (writeParameters != null) animator.parameters?.let(writeParameters)
        return motion.state
    }
}
