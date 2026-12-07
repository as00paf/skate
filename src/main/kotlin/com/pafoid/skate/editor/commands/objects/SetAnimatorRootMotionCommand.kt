package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.ecs.components.Animator

/** Changes the Animator's root motion settings (ANI-45). */
class SetAnimatorRootMotionCommand(private val animator: Animator, settings: RootMotionSettings) : Command {
    private val before = animator.rootMotion
    private val after = settings.copy(rootBone = settings.rootBone.trim())

    val isNoOp: Boolean get() = before == after

    override fun execute() { animator.rootMotion = after }
    override fun undo() { animator.rootMotion = before }
    override fun getDisplayName(): String = "Set Animator Root Motion"
    override fun getTargetName(): String? = animator.gameObject?.name
}
