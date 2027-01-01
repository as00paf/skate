package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.DEFAULT_CLIP_BLEND
import com.pafoid.skate.engine.gameplay.WritesAnimationParameters

/**
 * With a controller, a request (bool parameter) goes out when the state changes and the controller's transitions
 * blend to it; [CharacterAnimationComponent.blendTimes] override its fade times.
 */
object CharacterAnimationDriver {

    /** For the Animator window's "Written by the character" suggestions. Empty without a [WritesAnimationParameters]. */
    fun writtenParameters(animator: Animator?): List<ParameterDef> {
        val go = animator?.gameObject ?: return emptyList()
        return go.components.firstNotNullOfOrNull { it as? WritesAnimationParameters }?.animationParameters ?: emptyList()
    }

    private fun applyRates(animation: CharacterAnimationComponent, animator: Animator) {
        animator.stateMachine?.playbackRates?.let { rates ->
            if (rates != animation.rates) {
                rates.clear()
                rates.putAll(animation.rates)
            }
        }
        animator.playbackSpeed = animation.clip?.let { animation.rates[it] } ?: 1f
    }

    /** After the clip was requested: a new clip starts without them. */
    private fun applyMove(animation: CharacterAnimationComponent, animator: Animator) {
        animator.clipTime = animation.clipTime
        animator.bodyMoves = animation.bodyMoves
        val clip = animation.clip
        val machine = animator.stateMachine
        if (clip == null || machine == null) return
        machine.stateTimes.clear()
        if (!animation.clipTime.isNaN()) machine.stateTimes[clip] = animation.clipTime
        if (animation.bodyMoves.any) machine.bodyMoves[clip] = animation.bodyMoves else machine.bodyMoves.remove(clip)
    }

    /**
     * A mount change always re-requests: it swaps clip sets even when the state name stays the same (on-foot IDLE ->
     * riding IDLE). Null [animator]: the state is still remembered. Bools and triggers go out every frame, with or
     * without a request; triggers once.
     */
    fun apply(animation: CharacterAnimationComponent, animator: Animator?) {
        val parameters = animator?.parameters
        if (parameters != null) {
            animation.bools.forEach(parameters::setBool)
            animation.triggers.forEach(parameters::setTrigger)
        }
        animation.triggers.clear()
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
            applyRates(animation, animator)
            val other = animation.requestedState != animation.state || animation.clip != animation.shownClip
            if (other || animation.remount) {
                val once = animation.nextBlend.takeUnless { it.isNaN() }
                val asked = animation.blendTime.takeUnless { it.isNaN() } ?: DEFAULT_CLIP_BLEND
                animation.clip?.let { clip -> animator.play(clip, once ?: blendTimes[clip] ?: asked) }
                animation.nextBlend = Float.NaN
            }
            applyMove(animation, animator)
            parameters?.let { p -> animation.floats.forEach(p::setFloat) }
        }
        animation.state = animation.requestedState
        animation.shownClip = animation.clip
        animation.remount = false
    }
}
