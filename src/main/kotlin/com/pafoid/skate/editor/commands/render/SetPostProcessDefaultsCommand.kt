package com.pafoid.skate.editor.commands.render

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.post.PostProcessProfile

/**
 * Sets the project's post-processing defaults (REN-45 §5.3). The panel previews edits live, so [before] is the
 * profile from before the gesture and [after] the one it ended on; execute is idempotent.
 */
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
