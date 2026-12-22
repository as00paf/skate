package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.FlickPlayback
import com.pafoid.skate.engine.gameplay.FlickProfile
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Moves this object's transform away from the pose the other systems gave it this frame and back, so it fits objects
 * placed by code (cameras, ridden mounts, attached items); a physics body is left alone.
 */
@Serializable
class FlickComponent(
    /** Character whose state plays the flick (blank: this object). */
    @GameObjectRef var characterName: String = "",
    /** Character states that play it, as its animation sees them (on foot: IDLE, WALK, RUN, TAKEOFF, AIR). */
    var states: List<String> = listOf("WALK", "RUN"),
    var profile: FlickProfile = DEFAULT_FLICK_STEP.copy(),
) : Component() {

    @Transient
    val playback = FlickPlayback()

    /** The pose the other systems gave this object, and the one the flick set (to take it off only if still there). */
    @Transient
    internal val baseTranslation = Vector3f()

    @Transient
    internal val baseRotation = Vector3f()

    @Transient
    internal val baseOrientation = Quaternionf()

    @Transient
    internal val flickedTranslation = Vector3f()

    @Transient
    internal val flickedRotation = Vector3f()

    @Transient
    internal var applied: Boolean = false

    @Transient
    internal var wasActive: Boolean = false

    override fun reset() {
        playback.stop()
        applied = false
        wasActive = false
    }
}

val DEFAULT_FLICK_STEP = FlickProfile(durationSec = 0.45f, peak = 0.5f, lift = 0.04f, rollDeg = 1.5f, repeat = true)
