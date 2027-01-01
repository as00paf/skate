package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.render.renderer.ModelRenderer
import com.pafoid.skate.engine.render.rhi.RhiContext

/** Far to near, over the opaque scene, the sky and water, with the frame the geometry pass began. */
class TransparentPass(
    private val modelRenderer: ModelRenderer,
    private val frameBuffer: FrameBuffer,
    private val sceneFrame: SceneFrame,
    private val useFbo: Boolean,
) : BaseRenderPass() {

    override val name: String = "TransparentPass"
    override val inputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR, RenderResourceIds.SCENE_DEPTH)
    override val outputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR)
    override val description: String = "Renders alpha-blended meshes over the opaque scene"

    private val presentedViewport = PresentedViewport()

    override fun execute(scene: Scene) {
        val queue = sceneFrame.transparent
        if (!sceneFrame.began || queue.size == 0) return
        val cmd = RhiContext.require().commandList()
        cmd.beginPass(
            if (useFbo) frameBuffer.sceneTarget else null,
            viewport = presentedViewport.of(frameBuffer, useFbo),
        )
        queue.sort()
        GeometryPass.drawItems(queue, sceneFrame, modelRenderer)
        cmd.endPass()
        queue.clear()
    }

    /** Also when disabled or skipped, so items never leak into the next frame. */
    override fun cleanup() {
        sceneFrame.transparent.clear()
    }
}
