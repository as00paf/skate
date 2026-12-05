package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.FlickPlayback
import com.pafoid.skate.engine.gameplay.FlickProfile
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f

/**
 * Plays a [FlickProfile] on this object while a character is in one of [states] (GPL-46): a step bob of a camera
 * while its character walks, a held item's jolt on a jump. The flick moves this object's transform away from the pose
 * the other systems gave it this frame and back, so it fits objects placed by code (cameras, ridden mounts, attached
 * items); a physics body is left alone. `FlickSystem` plays it, `FlickRestoreSystem` takes it off before the next frame.
 */
@Serializable
class FlickComponent(
    /** Character whose state plays the flick (blank: this object). */
    @GameObjectRef var characterName: String = "",
    /** Character states that play it, as its animation sees them (on foot: IDLE, WALK, RUN, TAKEOFF, AIR). */
    var states: List<String> = listOf("WALK", "RUN"),
    var profile: FlickProfile = DEFAULT_STEP.copy(),
) : Component() {

    @Transient
    val playback = FlickPlayback()

    /** The pose the other systems gave this object, and the one the flick set (to take it off only if still there). */
    @Transient
    internal val baseTranslation = Vector3f()

    @Transient
    internal val baseRotation = Vector3f()

    @Transient
    internal val flickedTranslation = Vector3f()

    @Transient
    internal val flickedRotation = Vector3f()

    /** A flick pose is on the transform now. */
    @Transient
    internal var applied: Boolean = false

    /** The character was in one of [states] last frame. */
    @Transient
    internal var wasActive: Boolean = false

    override fun reset() {
        playback.stop()
        applied = false
        wasActive = false
    }

    companion object {
        /** A step: a small rise and sway, again and again while walking or running. */
        val DEFAULT_STEP = FlickProfile(durationSec = 0.45f, peak = 0.5f, lift = 0.04f, rollDeg = 1.5f, repeat = true)
    }
}
