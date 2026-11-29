package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.animation.graph.AnimParameters
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * How a character's state reaches its [Animator] (GPL-40 §2.1, GPL-40f). The character's state systems (on-foot
 * `LocomotionSystem`, a game's own, such as the skater's `SkateStateSystem`) [request] the state and clip of the
 * frame and [setFloat] the per-frame parameters (speed, air time...); `CharacterAnimationSystem` alone applies them
 * to the [Animator]. The state-to-clip maps stay on the state components (`LocomotionComponent.animations`, the
 * skater's riding map): two state sets of one character share names (on-foot IDLE, riding IDLE) with other clips.
 */
@Serializable
class CharacterAnimationComponent(
    /**
     * Fade time in seconds into each clip or controller state. With a controller they replace its transition fades;
     * without one they are the crossfade of the clip (default [DEFAULT_BLEND]).
     */
    var blendTimes: Map<String, Float> = emptyMap(),
) : Component() {

    /** State the animator was last driven with ("" before the first frame). */
    @Transient
    var state: String = ""

    /** State requested this frame. */
    @Transient
    var requestedState: String = ""

    /** Clip (or controller state) to play when the state changes; null plays nothing. */
    @Transient
    var clip: String? = null

    /** The character got on or off its mount this frame: the clip set changes even if the state name stays. */
    @Transient
    var remount: Boolean = false

    /** Set by [request]; cleared once `CharacterAnimationSystem` applied it. */
    @Transient
    var pending: Boolean = false

    /**
     * Parameters written this frame (floats, bools, triggers), all copied to the animator's controller parameters,
     * declared there or not.
     */
    @Transient
    val parameters: AnimParameters = AnimParameters()

    /** The floats written this frame. */
    val floats: Map<String, Float> get() = parameters.floatValues

    /** Requests [motion]'s state and clip for this frame and clears last frame's parameters. */
    fun request(motion: CharacterMotion) {
        requestedState = motion.state
        clip = motion.animation
        remount = motion.mount != MountRequest.NONE
        parameters.clear()
        pending = true
    }

    fun setFloat(name: String, value: Float) = parameters.setFloat(name, value)

    override fun reset() {
        state = ""
        requestedState = ""
        clip = null
        remount = false
        pending = false
        parameters.clear()
    }

    companion object {
        /** Crossfade of a clip with no entry in [blendTimes] (single-clip playback only). */
        const val DEFAULT_BLEND = 0.2f

        /**
         * [go]'s component, added when missing with [blendTimes] (a character saved before GPL-40f: none, or its
         * behavior's). A component already there keeps its own (edited in the inspector). The Skater prefab adds its
         * own, with the skater's blend times.
         */
        fun of(go: GameObject, blendTimes: () -> Map<String, Float> = { emptyMap() }): CharacterAnimationComponent =
            go.getComponent<CharacterAnimationComponent>() ?: CharacterAnimationComponent(blendTimes()).also { go.addComponent(it) }
    }
}
