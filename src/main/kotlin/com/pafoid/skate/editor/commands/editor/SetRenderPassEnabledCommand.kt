package com.pafoid.skate.editor.commands.editor

import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import com.pafoid.skate.engine.render.graph.RenderGraph
import com.pafoid.skate.editor.commands.CommandNames

/**
 * Switches a render pass, or one stage of it ([stageId], e.g. a post effect), on or off from the Render Graph window
 * (EDT-54 §6). Undoable (EDT-120): a post-processing stage is the saved enable flag of its effect, in the project
 * defaults or in the scene's override (REN-45 §4.1), so the toggle changes project or scene data.
 *
 * Undo puts back the state read before [execute], not the opposite of [enabled]: toggling to the value a pass already
 * has changes nothing, and its undo changes nothing either.
 */
class SetRenderPassEnabledCommand(
    private val graph: RenderGraph,
    private val passId: String,
    private val enabled: Boolean,
    private val stageId: String? = null,
    /** Runs after every change this command makes (execute, undo, redo): the caller marks what it saved as unsaved. */
    private val onChanged: () -> Unit = {},
) : ExecutionTrackedCommand {

    /** False when the pass or stage is unknown or required (nothing changed). */
    var applied = false
        private set

    private var before: Boolean? = null

    /** The pass's or stage's current state, null when the graph has no such pass or stage. */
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

    /** Nothing goes into the history when the pass or stage could not change. */
    override fun wasSuccessful(): Boolean = applied

    override fun getDisplayName(): String = "Set Render Pass Enabled"

    /** String key, translated by [CommandNames.targetName]. */
    override fun getTargetName(): String = "window.render_graph"
}
