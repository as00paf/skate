package com.pafoid.skate.editor.commands.editor

import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import com.pafoid.skate.engine.render.graph.RenderGraph
import com.pafoid.skate.editor.commands.CommandNames

/**
 * Switches a render pass, or one stage of it ([stageId], e.g. a post effect), on or off from the Render Graph window.
 */
class SetRenderPassEnabledCommand(
    private val graph: RenderGraph,
    private val passId: String,
    private val enabled: Boolean,
    private val stageId: String? = null,
    /** Runs after every change this command makes (execute, undo, redo): the caller marks what it saved as unsaved. */
    private val onChanged: () -> Unit = {},
) : ExecutionTrackedCommand {

    var applied = false
        private set

    private var before: Boolean? = null

    private fun current(): Boolean? {
        val pass = graph.info().passes.firstOrNull { it.id == passId } ?: return null
        return if (stageId == null) pass.enabled else pass.stages.firstOrNull { it.id == stageId }?.enabled
    }

    private fun set(value: Boolean): Boolean =
        if (stageId == null) graph.setEnabled(passId, value) else graph.setStageEnabled(passId, stageId, value)

    override fun execute() {
        if (before == null) before = current()
        applied = before != null && set(enabled)
        if (applied) onChanged()
    }

    override fun undo() {
        val previous = before ?: return
        if (applied && set(previous)) onChanged()
    }

    override fun wasSuccessful(): Boolean = applied

    override fun getDisplayName(): String = "Set Render Pass Enabled"

    override fun getTargetName(): String = "window.render_graph"
}
