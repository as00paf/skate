package com.pafoid.skate.engine.animation

/**
 * The combat part of `engine:Animations/humanoid.controller.json`. Gameplay sets these through
 * `CharacterAnimationComponent`; the controller decides how they blend.
 *
 * - Layer "upper body" (override, spine up): [AIM] holds the pistol aim, pitched by [AIM_PITCH]; [MELEE] swings a
 *   punch, then the layer goes back to aiming or off.
 * - Layer "recoil" (additive, spine up): [FIRE] adds the shot's kick to whatever the arms do, so a shot keeps the
 *   aim's pitch.
 * - Layer "hit" (additive, whole body): [HIT] adds a flinch over any state.
 * - Base state [DEATH]: requested like any other state (`CharacterMotion` with this animation), for when the ragdoll
 *   is off. It turns the other layers off.
 */
object CombatAnimation {
    /** Bool. */
    const val AIM = "aim"

    /** Float, degrees, + down, as `PlayerController.aimPitch`: [AIM_PITCH_UP] to [AIM_PITCH_DOWN] (clamped by the blend). */
    const val AIM_PITCH = "aimPitch"

    /** Triggers. */
    const val FIRE = "fire"
    const val MELEE = "melee"
    const val HIT = "hit"

    /** Base-layer state (and its bool request). */
    const val DEATH = "death"

    /** The pitch of the right arm in the aim-up and aim-down clips, measured on the source rig. */
    const val AIM_PITCH_UP = -69f
    const val AIM_PITCH_DOWN = 79f

    const val UPPER_BODY_LAYER = "upper body"
    const val RECOIL_LAYER = "recoil"
    const val HIT_LAYER = "hit"
}
