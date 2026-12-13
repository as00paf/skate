package com.pafoid.skate.editor.commands.render

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.post.PostProcessProfile

class SetPostProcessDefaultsCommand(
    private val config: PostProcessConfig,
    private val before: PostProcessProfile,
    after: PostProcessProfile,
) : Command {
    private val after = after.clamped()

    val isNoOp: Boolean get() = before == after

    override fun execute() {
        config.projectDefaults = after
    }

    override fun undo() {
        config.projectDefaults = before
    }

    override fun getDisplayName(): String = "Set Post-Processing Defaults"
    override fun getTargetName(): String? = null
}
