package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.CompositeCommand
import com.pafoid.skate.editor.commands.editor.SetRenderPassEnabledCommand
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.events.RenderGraphAction
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.render.graph.RenderGraph
import com.pafoid.skate.engine.render.post.PostProcessComponent
import com.pafoid.skate.engine.render.post.PostProcessParam
import com.pafoid.skate.engine.render.renderer.passes.PostEffect

/**
 * Runs the Render Graph window's toggles as undoable commands (EDT-54 §6, EDT-120).
 *
 * - A whole pass switched off lasts for the session of a project: every pass runs again when a project opens (not an
 *   edit, so nothing goes into the history).
 * - A stage of the post-processing pass is the saved enable flag of its effect (REN-45 §4.1): it stays as saved.
 */
class RenderGraphActionHandler(
    eventSystem: EventSystem,
    private val undoRedoManager: UndoRedoManager,
    private val graph: () -> RenderGraph,
    /** The scene the post-processing stage toggles edit when it overrides the effect (REN-45 §4.1). */
    private val currentScene: () -> Scene? = { null },
) {
    init {
        eventSystem.subscribe<RenderGraphAction.SetPassEnabled> { event ->
            val stage = event.stageId
            val onChanged = if (stage == null) ({}) else ({ markSceneIfOverridden(stage) })
            undoRedoManager.executeCommand(SetRenderPassEnabledCommand(graph(), event.passId, event.enabled, stage, onChanged))
        }
        eventSystem.subscribe<RenderGraphAction.EnableAll> { enableAll() }
        eventSystem.subscribe<ProjectEvent.Opened> { disabledPasses(graph()).forEach { graph().setEnabled(it, true) } }
    }

    /**
     * A post-processing stage toggle wrote into the scene when the scene overrides that effect's flag: the scene then
     * has unsaved changes. Otherwise it wrote the project defaults, which mark the project unsaved themselves.
     */
    private fun markSceneIfOverridden(stageId: String) {
        val scene = currentScene() ?: return
        val component = scene.components.firstOrNull { it is PostProcessComponent } as PostProcessComponent? ?: return
        val effect = PostEffect.entries.firstOrNull { it.name == stageId } ?: return
        if (component.overrides(PostProcessParam.toggleOf(effect))) scene.isDirty = true
    }

    private fun disabledPasses(g: RenderGraph): List<String> =
        g.info().passes.filter { !it.enabled && !it.required }.map { it.id }

    /** Every pass switched off goes back on, as one undo step; nothing is recorded when all already run. */
    private fun enableAll() {
        val g = graph()
        val steps = disabledPasses(g).map { id -> { SetRenderPassEnabledCommand(g, id, true) } }
        if (steps.isEmpty()) return
        undoRedoManager.executeCommand(CompositeCommand(ENABLE_ALL_KEY, "Enable passes", steps))
    }

    companion object {
        const val ENABLE_ALL_KEY = "command.CompositeCommand.enable_passes"
    }
}
