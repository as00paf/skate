package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.render.renderer.SkinSource
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.ColorTarget
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.render.renderer.ModelRenderer
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import com.pafoid.skate.engine.utils.TextureSlots
import org.joml.Matrix4f
import org.joml.Vector2f

/**
 * Editor selection and hover outline (REN-58), drawn over the post-processed image, before the debug visuals:
 *
 * 1. Mask: the meshes of the selected and hovered hierarchies ([SelectionOutline.collect]) are drawn into an offscreen
 *    RGBA target without depth test, so all sub-meshes merge into one silhouette per state, recording whether each
 *    pixel is visible against the scene depth (`selection_mask.glsl`).
 * 2. Outline: a full-screen pass blends the outline colour over the scene target on the pixels just outside a
 *    silhouette, within a fixed pixel width (`selection_outline.glsl`). Hidden parts are faint, hover is thinner and
 *    semi-transparent.
 *
 * Nothing runs (no target, no draw) while nothing is selected or hovered, while the scene runs, or without the scene
 * framebuffer (exported games). The shaders are resolved on first use.
 */
class SelectionOutlinePass(
    private val maskShader: () -> Shader?,
    private val outlineShader: () -> Shader?,
    private val modelRenderer: ModelRenderer,
    private val frameBuffer: FrameBuffer,
    private val cameraManager: CameraManager,
    private val useFbo: Boolean,
    private val vaoLoader: VAOLoader,
    private val device: () -> RhiDevice = RhiContext::require,
) : BaseRenderPass() {

    override val name: String = "SelectionOutlinePass"
    override val inputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR, RenderResourceIds.SCENE_DEPTH)
    override val outputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR)
    override val description: String = "Outlines the selected and hovered objects in the editor"

    private val mask = ColorTarget(device)
    private val selected = ArrayList<GameObject>()
    private val hovered = ArrayList<GameObject>()
    private val inverseProjection = Matrix4f()
    private val invTargetSize = Vector2f()
    private val outlinePipeline = PipelineCache(PipelineStates.SELECTION_OUTLINE, device)
    private var quad: MeshPart? = null

    /** The silhouette mask of the last frame that drew an outline (GPU tests read it back). */
    internal val maskTarget: RhiRenderTarget? get() = mask.target

    /** Whether the last frame drew an outline. */
    var drewLastFrame: Boolean = false
        private set

    override fun execute(scene: Scene) {
        drewLastFrame = false
        if (!useFbo || !SelectionOutline.collect(scene, selected, hovered)) return
        val maskProgram = maskShader() ?: return
        val outlineProgram = outlineShader() ?: return
        val quadPart = quad() ?: return
        val quadInput = quadPart.input ?: return

        val width = frameBuffer.width
        val height = frameBuffer.height
        mask.ensure(width, height)
        val cmd = device().commandList()

        cmd.beginPass(mask.target, clear = CLEAR)
        cmd.setScissor(null)
        val camera = cameraManager.camera
        maskProgram.start()
        maskProgram.uploadMat4f(Uniforms.PROJECTION_MATRIX, camera.projection)
        maskProgram.uploadMat4f(Uniforms.VIEW_MATRIX, camera.view)
        maskProgram.uploadMat4f(Uniforms.INVERSE_PROJECTION, camera.projection.invert(inverseProjection))
        maskProgram.uploadVec2f(Uniforms.INV_TARGET_SIZE, invTargetSize.set(1f / width, 1f / height))
        maskProgram.uploadTexture(Uniforms.SCENE_DEPTH, DEPTH_SLOT)
        cmd.setTexture(DEPTH_SLOT, frameBuffer.target.depthTexture())
        maskProgram.uploadFloat(Uniforms.OUTLINE_HOVER, 0f)
        selected.forEach { drawMask(it, maskProgram) }
        maskProgram.uploadFloat(Uniforms.OUTLINE_HOVER, 1f)
        hovered.forEach { drawMask(it, maskProgram) }
        maskProgram.stop()
        cmd.setTexture(DEPTH_SLOT, null) // the next pass renders into the target owning this depth texture
        cmd.endPass()

        cmd.beginPass(frameBuffer.target)
        outlineProgram.start()
        outlineProgram.uploadTexture(Uniforms.SELECTION_MASK, MASK_SLOT)
        outlineProgram.uploadFloat(Uniforms.OUTLINE_WIDTH, if (selected.isEmpty()) 0f else SelectionOutline.width)
        outlineProgram.uploadFloat(Uniforms.HOVER_WIDTH, if (hovered.isEmpty()) 0f else SelectionOutline.hoverWidth)
        outlineProgram.uploadVec3f(Uniforms.OUTLINE_COLOR, SelectionOutline.color)
        outlineProgram.uploadFloat(Uniforms.HOVER_OPACITY, SelectionOutline.hoverOpacity)
        outlineProgram.uploadFloat(Uniforms.OCCLUDED_OPACITY, SelectionOutline.OCCLUDED_OPACITY)
        cmd.setTexture(MASK_SLOT, mask.target?.colorTexture())
        outlinePipeline.get(outlineProgram, quadInput.layout)?.let { pipeline ->
            cmd.setPipeline(pipeline)
            cmd.setVertexInput(quadInput)
            cmd.drawIndexed(quadPart.vertexCount)
            drewLastFrame = true
        }
        outlineProgram.stop()
        cmd.setTexture(MASK_SLOT, null)
        cmd.endPass()
    }

    private fun drawMask(go: GameObject, program: Shader) {
        val renderComponent = go.getComponent<RenderComponent>() ?: return
        val transform = go.getComponent<Transform>() ?: return
        modelRenderer.render(
            transform = SkinSource.transformOf(go, renderComponent.model, transform),
            renderComponent = renderComponent,
            shader = program,
            skeletonComponent = SkinSource.skeletonOf(go, renderComponent.model),
            mask = true,
        )
    }

    private fun quad(): MeshPart? {
        if (quad == null) {
            quad = vaoLoader.loadToVAO(
                positions = floatArrayOf(-1f, -1f, 0f, 1f, -1f, 0f, 1f, 1f, 0f, -1f, 1f, 0f),
                textureCoords = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f),
                normals = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f),
                indices = intArrayOf(0, 1, 2, 2, 3, 0),
            )
        }
        return quad
    }

    fun destroy() {
        quad?.let { vaoLoader.deleteVAO(it.vaoId) }
        quad = null
        outlinePipeline.close()
        mask.destroy()
    }
}

/** Nothing selected, nothing hovered. */
private val CLEAR = ClearValues(floatArrayOf(0f, 0f, 0f, 0f), null)

/** Past the PBR slots, so the base colour texture of alpha-masked parts keeps slot 0. */
private const val DEPTH_SLOT = TextureSlots.COUNT
private const val MASK_SLOT = 0
