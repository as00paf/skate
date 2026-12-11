package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.NonPickable
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.render.renderer.SkinSource
import com.pafoid.skate.engine.ecs.components.SpriteRenderer
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.PickingTexture
import com.pafoid.skate.engine.render.data.Renderable2D
import com.pafoid.skate.engine.render.renderer.ModelRenderer
import com.pafoid.skate.engine.render.renderer.PickingRenderer
import com.pafoid.skate.engine.render.renderer.Renderer2D
import com.pafoid.skate.engine.render.renderer.RenderTraversal
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.utils.EntityIdEncoder
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms

/**
 * Renders entity ids into [pickingTexture] for the pixel under the mouse. Renders on demand: only in frames after
 * [requestPick]. While the pointer hovers the viewport the editor reads a pixel every frame, so the texture stays one
 * frame old; elsewhere the pass costs nothing. A read of a stale texture first renders it with [renderNow].
 */
class PickingPass(
    private val pickingTexture: PickingTexture,
    private val pickingShader3D: Shader,
    private val pickingRenderer: PickingRenderer,
    private val renderer2D: Renderer2D,
    private val pickingShader: Shader,
    private val modelRenderer: ModelRenderer,
    private val cameraManager: CameraManager,
    /** Extra id draws after the meshes (water surfaces). */
    private val extraPicking: (Scene) -> Unit = {},
) : BaseRenderPass() {

    override val name: String = "PickingPass"
    override val outputs: Set<String> = setOf(RenderResourceIds.PICKING_IDS)

    override val onDemand: Boolean = true
    override val description: String = "Renders object IDs for mouse picking and selection"

    fun destroy() = pickingRenderer.destroy()

    fun resize(width: Int, height: Int) {
        pickingTexture.resize(width, height)
    }

    private val schedule = PickingSchedule()

    /** Rendered in the last frame (or just now), so it can be read as is. */
    val isFresh: Boolean get() = schedule.fresh

    override val ranThisFrame: Boolean get() = isEnabled && schedule.fresh

    fun requestPick() = schedule.request()

    override fun execute(scene: Scene) {
        if (schedule.onFrame()) render(scene)
    }

    /** Outside the render graph. */
    fun renderNow(scene: Scene) {
        if (!isEnabled) return
        render(scene)
        schedule.onRenderedNow()
    }

    private fun render(scene: Scene) {
        // Every draw below sets its own pipeline; only the scissor could be left over (ImGui, runtime UI)
        val cmd = RhiContext.require().commandList()
        cmd.beginPass(pickingTexture.target, clear = CLEAR)
        cmd.setScissor(null)

        renderer2D.bindCamera(cameraManager.camera)
        render2D(scene, pickingShader)
        render3DPicking(scene)
        extraPicking(scene)
        pickingRenderer.draw()

        cmd.endPass()
    }

    private fun render3DPicking(scene: Scene) {
        val camera = cameraManager.camera

        pickingShader3D.start()
        pickingShader3D.uploadMat4f(Uniforms.PROJECTION_MATRIX, camera.projection)
        pickingShader3D.uploadMat4f(Uniforms.VIEW_MATRIX, camera.view)

        forEachPickable(scene) { go ->
            // Same components the geometry pass draws: a disabled render component is not a click target
            val renderComponent = go.getComponent<RenderComponent>()?.takeIf { it.enabled }
            val transform = go.getComponent<Transform>()?.takeIf { it.enabled }
            if (renderComponent != null && transform != null) {
                val skeletonComponent = SkinSource.skeletonOf(go, renderComponent.model)

                pickingShader3D.uploadFloat(Uniforms.ENTITY_ID, EntityIdEncoder.encode(go.uId))
                pickingShader3D.uploadBoolean(Uniforms.USE_BATCH, false)

                modelRenderer.render(
                    transform = SkinSource.transformOf(go, renderComponent.model, transform),
                    renderComponent = renderComponent,
                    shader = pickingShader3D,
                    skeletonComponent = skeletonComponent,
                    simple = true
                )
            }
        }
        pickingShader3D.stop()
    }

    private fun render2D(scene: Scene, shader: Shader) {
        renderer2D.bindShader(shader)
        renderer2D.bindCamera(cameraManager.camera)

        forEachPickable(scene) { go ->
            go.getComponent<SpriteRenderer>()?.takeIf { it.enabled }?.let { sprite ->
                go.getComponent<Transform>()?.takeIf { it.enabled }?.let {
                    renderer2D.add(Renderable2D(sprite, it.worldMatrix))
                }
            }
        }
        renderer2D.render()
        renderer2D.clear()
    }

    companion object {
        private val CLEAR = ClearValues(floatArrayOf(0f, 0f, 0f, 0f), 1f)

        /** Hidden, disabled or locked objects prune their whole subtree; [NonPickable] skips only the object itself. */
        fun forEachPickable(node: GameObject, action: (GameObject) -> Unit) {
            for (go in node.children) {
                if (!RenderTraversal.isRendered(go) || go.isLocked) continue
                if (go.getComponent<NonPickable>() == null) action(go)
                forEachPickable(go, action)
            }
        }
    }
}

/** A request made during frame N renders in frame N's render graph, so reads in frame N+1 see a fresh texture. */
class PickingSchedule {
    private var requested = false

    var fresh = false
        private set

    fun request() {
        requested = true
    }

    /** Returns true when the pass must render this frame. */
    fun onFrame(): Boolean {
        val render = requested
        requested = false
        fresh = render
        return render
    }

    fun onRenderedNow() {
        fresh = true
    }
}
