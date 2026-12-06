package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.animation.AnimationLodSettings
import com.pafoid.skate.engine.ecs.components.Animator

/** Changes how often the Animator updates by camera distance and visibility. */
class SetAnimatorLodCommand(private val animator: Animator, lod: AnimationLodSettings) : Command {
    private val before = animator.lod
    private val after = lod.sanitized()

    val isNoOp: Boolean get() = before == after

    override fun execute() { animator.lod = after }
    override fun undo() { animator.lod = before }
    override fun getDisplayName(): String = "Set Animator LOD"
    override fun getTargetName(): String? = animator.gameObject?.name
}
