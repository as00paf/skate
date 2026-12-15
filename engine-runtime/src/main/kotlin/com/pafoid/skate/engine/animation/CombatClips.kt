package com.pafoid.skate.engine.animation

import com.pafoid.skate.engine.animation.edit.Reduction
import com.pafoid.skate.engine.animation.edit.RootMotionBake
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.retarget.RestPoseRetargeter
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton

/**
 * Enemy clips for the default humanoid, trimmed into [SOURCE] by `tools/scripts/quaternius_combat.py`
 * (credits in THIRD_PARTY_NOTICES.md) and retargeted onto James. `CombatClipsTest` keeps the shipped files current.
 */
object CombatClips {
    const val DIR = "engine:Animations/Combat/"

    const val SOURCE = DIR + "QuaterniusCombat.glb"

    /** [name] is the clip name the controller uses (the file is `<name>.skanim`). */
    data class Spec(val source: String, val seconds: Float, val name: String) {
        val reference: String get() = "$DIR$name.skanim"
    }

    const val AIM_NEUTRAL = "combat_aim_neutral"
    const val AIM_UP = "combat_aim_up"
    const val AIM_DOWN = "combat_aim_down"
    const val FIRE = "combat_fire"
    const val MELEE = "combat_melee"
    const val HIT = "combat_hit"
    const val DEATH = "combat_death"

    /** In the source file's order. */
    val SPECS = listOf(
        Spec("Pistol_Aim_Neutral", 0.167f, AIM_NEUTRAL),
        Spec("Pistol_Aim_Up", 0.167f, AIM_UP),
        Spec("Pistol_Aim_Down", 0.167f, AIM_DOWN),
        Spec("Pistol_Shoot", 0.633f, FIRE),
        Spec("Punch_Cross", 1f, MELEE),
        Spec("Hit_Chest", 0.333f, HIT),
        Spec("Death01", 2.4f, DEATH),
    )

    /** The loader names every clip after the file, so clips are matched by position. */
    fun build(animations: List<Animation>, source: Skeleton, target: Skeleton): List<SkClip> =
        SPECS.zip(animations).map { (spec, clip) -> author(spec, clip, source, target) }

    fun author(spec: Spec, clip: Animation, source: Skeleton, target: Skeleton): SkClip {
        val retargeted = RestPoseRetargeter.retarget(clip, source, target)
        // Reduced: the retargeter keys every bone on every frame, most of them constant.
        return Reduction.reduce(RootMotionBake.bake(SkAnimFormat.fromAnimation(retargeted), clip, target)).copy(name = spec.name)
    }
}
