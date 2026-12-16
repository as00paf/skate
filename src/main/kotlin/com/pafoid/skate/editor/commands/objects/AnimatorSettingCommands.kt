package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.animation.AnimationLodSettings
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.graph.AnimatorMaskDef
import com.pafoid.skate.engine.ecs.components.Animator

/** Sets one of [animator]'s settings, named after its game object. */
open class AnimatorSettingCommand<T>(animator: Animator, before: T, after: T, write: Animator.(T) -> Unit) :
    SetValueCommand<T>(before, after, { animator.gameObject?.name }, { animator.write(it) })

class SetAnimatorLodCommand(animator: Animator, lod: AnimationLodSettings) :
    AnimatorSettingCommand<AnimationLodSettings>(animator, animator.lod, lod.sanitized(), { this.lod = it })

class SetAnimatorMaskCommand(animator: Animator, mask: AnimatorMaskDef) :
    AnimatorSettingCommand<AnimatorMaskDef>(animator, animator.mask, mask, { this.mask = it })

class SetAnimatorRootMotionCommand(animator: Animator, settings: RootMotionSettings) : AnimatorSettingCommand<RootMotionSettings>(
    animator, animator.rootMotion, settings.copy(rootBone = settings.rootBone.trim()), { rootMotion = it },
)
