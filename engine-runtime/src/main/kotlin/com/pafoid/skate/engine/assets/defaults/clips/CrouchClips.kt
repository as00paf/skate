package com.pafoid.skate.engine.assets.defaults.clips

import com.pafoid.skate.engine.animation.edit.Reduction
import com.pafoid.skate.engine.animation.edit.RootMotionBake
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.retarget.RestPoseRetargeter
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton

/**
 * On-foot crouch clips, trimmed into [SOURCE] by `tools/scripts/quaternius_crouch.py` (credits in
 * THIRD_PARTY_NOTICES.md) and retargeted onto James. They play in place: locomotion moves the body.
 * `CrouchClipsTest` keeps the shipped files current.
 */
object CrouchClips {
    const val DIR = "engine:Animations/Parkour/"

    const val SOURCE = DIR + "QuaterniusCrouch.glb"

    /** [name] is the clip name locomotion asks for (the file is `<name>.skanim`). */
    data class Spec(val source: String, val seconds: Float, val name: String) {
        val reference: String get() = "$DIR$name.skanim"
    }

    const val IDLE = "parkour_crouch_idle"
    const val WALK = "parkour_crouch_walk"

    /** In the source file's order. */
    val SPECS = listOf(
        Spec("Crouch_Idle_Loop", 2.933f, IDLE),
        Spec("Crouch_Fwd_Loop", 2f, WALK),
    )

    private val FEET = listOf("LeftFoot", "RightFoot")

    /** The loader names every clip after the file, so clips are matched by position. */
    fun build(animations: List<Animation>, source: Skeleton, target: Skeleton): List<SkClip> =
        SPECS.zip(animations).map { (spec, clip) -> author(spec, clip, source, target) }

    /** The hips are lowered so the lower foot of the first frame stands on James' floor (his legs are not the mannequin's). */
    fun author(spec: Spec, clip: Animation, source: Skeleton, target: Skeleton): SkClip {
        val retargeted = RestPoseRetargeter.retarget(clip, source, target)
        val grounded = RootMotionBake.groundHips(SkAnimFormat.fromAnimation(retargeted), retargeted, target, FEET)
        return Reduction.reduce(grounded).copy(name = spec.name, loop = true)
    }
}
