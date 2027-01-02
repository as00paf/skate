package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.RootAxes
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * State systems [request] the frame's state and clip and [setFloat] its parameters; `CharacterAnimationSystem` alone
 * applies them to the [Animator]. The state-to-clip maps stay on the state components: two state sets of one
 * character share names (on-foot IDLE, riding IDLE) with other clips.
 */
@Serializable
class CharacterAnimationComponent(
    /** Seconds by clip or state. With a controller they replace its transition fades. */
    var blendTimes: Map<String, Float> = emptyMap(),
) : Component() {

    /** "" before the first frame. */
    @Transient
    var state: String = ""

    @Transient
    var requestedState: String = ""

    /** Null plays nothing. */
    @Transient
    var clip: String? = null

    /** The [clip] of the last applied request. */
    @Transient
    var shownClip: String? = null

    /** The clip set changes even if the state name stays. */
    @Transient
    var remount: Boolean = false

    /** Cleared once `CharacterAnimationSystem` applied it. */
    @Transient
    var pending: Boolean = false

    @Transient
    val floats: MutableMap<String, Float> = LinkedHashMap()

    /** Kept across requests (an aim held over several frames). */
    @Transient
    val bools: MutableMap<String, Boolean> = LinkedHashMap()

    /** Sent once, on the next apply, even without a request (a shot, a hit). */
    @Transient
    val triggers: MutableSet<String> = LinkedHashSet()

    /** Playback rate by clip, for this frame only. */
    @Transient
    val rates: MutableMap<String, Float> = LinkedHashMap()

    /** Seconds into [clip]; NaN lets it play on. */
    @Transient
    var clipTime: Float = Float.NaN

    /** The part of [clip]'s root movement the body makes itself. */
    @Transient
    var bodyMoves: RootAxes = RootAxes.NONE

    /** Seconds the next clip fades in, once, instead of its own time; NaN: its own. */
    @Transient
    var nextBlend: Float = Float.NaN

    /** The fade to [clip] in seconds, unless [blendTimes] has one; NaN: [DEFAULT_CLIP_BLEND]. */
    @Transient
    var blendTime: Float = Float.NaN

    /** See [CharacterMotion.eitherFoot]. */
    @Transient
    var eitherFoot: Boolean = false

    /** Also clears last frame's parameters and rates. */
    fun request(motion: CharacterMotion) {
        requestedState = motion.state
        clip = motion.animation
        remount = motion.mount != MountRequest.NONE
        clipTime = motion.animationTime
        bodyMoves = motion.bodyMoves
        blendTime = motion.blendTime
        eitherFoot = motion.eitherFoot
        floats.clear()
        rates.clear()
        rates.putAll(motion.otherRates)
        motion.animation?.let { if (motion.animationRate != 1f) rates[it] = motion.animationRate }
        pending = true
    }

    fun setFloat(name: String, value: Float) {
        floats[name] = value
    }

    fun setBool(name: String, value: Boolean) {
        bools[name] = value
    }

    fun trigger(name: String) {
        triggers += name
    }

    override fun reset() {
        state = ""
        requestedState = ""
        clip = null
        shownClip = null
        remount = false
        pending = false
        clipTime = Float.NaN
        nextBlend = Float.NaN
        bodyMoves = RootAxes.NONE
        blendTime = Float.NaN
        eitherFoot = false
        floats.clear()
        rates.clear()
        bools.clear()
        triggers.clear()
    }
}

/** Single-clip playback only. */
const val DEFAULT_CLIP_BLEND = 0.2f

/** Added when missing, with no blend times. */
fun characterAnimationOf(go: GameObject): CharacterAnimationComponent =
    go.getComponent<CharacterAnimationComponent>() ?: CharacterAnimationComponent().also { go.addComponent(it) }
