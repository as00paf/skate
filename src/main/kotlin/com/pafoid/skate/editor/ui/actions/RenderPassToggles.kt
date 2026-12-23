package com.pafoid.skate.editor.ui.actions

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.render.graph.RenderGraph
import com.pafoid.skate.engine.render.post.PostProcessComponent
import com.pafoid.skate.engine.render.post.PostProcessParam
import com.pafoid.skate.engine.render.renderer.passes.PostEffect

object RenderPassToggles {
    fun setEnabled(
        graph: RenderGraph,
        passId: String,
        enabled: Boolean,
        stageId: String? = null,
        scene: Scene? = null,
    ): Boolean {
        val pass = graph.info().passes.firstOrNull { it.id == passId }
        return when {
            pass == null -> false
            stageId == null -> graph.setEnabled(pass.id, enabled)
            pass.stages.none { it.id == stageId } -> false
            else -> graph.setStageEnabled(passId, stageId, enabled).also { applied ->
                if (applied) markSceneIfOverridden(scene, stageId)
            }
        }
    }

    fun enableAll(graph: RenderGraph) {
        disabledPasses(graph).forEach { graph.setEnabled(it, true) }
    }

    fun disabledPasses(graph: RenderGraph): List<String> =
        graph.info().passes.filter { !it.enabled && !it.required }.map { it.id }

    private fun markSceneIfOverridden(scene: Scene?, stageId: String) {
        val component = scene?.components?.firstOrNull { it is PostProcessComponent } as PostProcessComponent?
        val effect = PostEffect.entries.firstOrNull { it.name == stageId }
        val overridden = component != null && effect != null && component.overrides(PostProcessParam.toggleOf(effect))
        if (!overridden) return
        scene.isDirty = true
        EditorViews.session?.undoRedo?.sceneEdits?.changedOutsideHistory(scene)
    }
}
