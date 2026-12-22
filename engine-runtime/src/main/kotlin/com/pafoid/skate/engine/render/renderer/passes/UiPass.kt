package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.render.renderer.Renderer2D

/**
 * Last, so bloom and FXAA never blur the UI and gizmos never draw over it.
 * @param targetSize read every frame: it changes on resize.
 */
class UiPass(
    private val renderer2D: Renderer2D,
    private val batchShader: Shader,
    private val bindTarget: () -> Unit,
    private val targetSize: () -> Pair<Int, Int>,
    private val endTarget: () -> Unit = {},
) : BaseRenderPass() {

    override val name: String = "UiPass"

    /** Drawn on top of the scene. */
    override val inputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR)
    override val outputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR)
    override val description: String = "Renders the runtime UI on top of the post-processed scene and debug visuals"

    override fun execute(scene: Scene) {
        val (width, height) = targetSize()
        if (renderer2D.ui.quadCount == 0) {
            // Nothing recorded: still reset the list so scissor state does not leak into the next frame
            renderer2D.renderUi(width, height)
            return
        }
        bindTarget()
        renderer2D.bindShader(batchShader)
        renderer2D.renderUi(width, height)
        endTarget()
    }
}
