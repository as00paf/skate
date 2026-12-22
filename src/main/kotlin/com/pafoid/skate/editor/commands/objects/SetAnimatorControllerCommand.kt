package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.Animator

class SetAnimatorControllerCommand(
    private val animator: Animator,
    private val path: String?,
    private val logger: LoggerService,
    private val loadClip: ((String) -> Animation?)? = null,
) : ReportsFailure {
    override val errorTitleKey = "error.animator_controller.title"
    private var succeeded = true
    private val before = animator.controllerPath

    val isNoOp: Boolean get() = before == path

    override fun execute() {
        succeeded = apply(path)
        if (!succeeded) apply(before)
    }

    override fun undo() {
        apply(before)
    }

    private fun apply(p: String?): Boolean {
        if (p == null) {
            animator.clearController()
            return true
        }
        return loadClip?.let { animator.loadController(p, logger, it) } ?: animator.loadController(p, logger)
    }

    override fun wasSuccessful(): Boolean = succeeded
    override fun getFailureReason(): String? = path

    override fun getDisplayName(): String = "Set Animator Controller"
    override fun getTargetName(): String? = animator.gameObject?.name
}
