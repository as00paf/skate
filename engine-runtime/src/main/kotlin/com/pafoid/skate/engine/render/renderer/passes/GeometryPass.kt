package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SpriteRenderer
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.data.Renderable2D
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.render.lighting.ModelBounds
import com.pafoid.skate.engine.render.renderer.MeshCuller
import com.pafoid.skate.engine.render.renderer.ModelRenderer
import com.pafoid.skate.engine.render.renderer.RenderTraversal
import com.pafoid.skate.engine.render.renderer.Renderer2D
import com.pafoid.skate.engine.render.renderer.SkinSource
import com.pafoid.skate.engine.render.renderer.SkyDomeRenderer
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.shadow.ShadowFrame
import com.pafoid.skate.engine.render.state.DrawQueue
import com.pafoid.skate.engine.render.state.SortKey
import com.pafoid.skate.engine.render.state.TransparentOrder
import org.joml.Matrix4f
import org.joml.Vector3f

/**
 * Blended meshes go to [TransparentPass] through [sceneFrame].
 * @param materialShader custom shaders replace the colour pass only; shadows and picking keep the engine shaders.
 */
class GeometryPass(
    private val defaultShader: Shader,
    private val batchShader: Shader,
    private val modelRenderer: ModelRenderer,
    val renderer2D: Renderer2D,
    private val skyDomeRenderer: SkyDomeRenderer,
    private val frameBuffer: FrameBuffer,
    private val sceneFrame: SceneFrame,
    private val useFbo: Boolean,
    private val cameraManager: CameraManager,
    private val materialShader: (String) -> Shader? = { null },
) : BaseRenderPass() {

    override val name: String = "GeometryPass"
    override val inputs: Set<String> =
        setOf(RenderResourceIds.SHADOW_MAP, RenderResourceIds.LOCAL_SHADOW_MAP, RenderResourceIds.CLOUD_SHADOW_MAP)
    override val optionalInputs: Set<String> =
        setOf(RenderResourceIds.SHADOW_MAP, RenderResourceIds.LOCAL_SHADOW_MAP, RenderResourceIds.CLOUD_SHADOW_MAP)
    override val outputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR, RenderResourceIds.SCENE_DEPTH)

    /** Without geometry the viewport is just the clear colour. */
    override val canDisable: Boolean = false
    override val description: String = "Renders opaque 3D geometry, sprites and the sky to the framebuffer"

    private val drawQueue = DrawQueue<SceneFrame.DrawItem>()
    private val renderables = ArrayList<Renderable2D>()
    private val cameraPosition = Vector3f()
    private val center = Vector3f()

    /** Meshes outside the camera frustum are not drawn (opaque and blended); off draws every rendered mesh. */
    val culler = MeshCuller()

    /** Repeated opaque meshes (same model, material and texture scale) draw as one instanced call per part. */
    val instancing = MeshInstancing()

    /** The INSTANCED variant of the default shader; null draws every mesh on its own. */
    var instancedShader: () -> Shader? = { null }

    /** The frame begins before the pass does: probe re-bakes draw into their own target. */
    override fun execute(scene: Scene) {
        renderables.clear()

        val environmentComponent = scene.getComponent<EnvironmentComponent>()?.takeIf { it.enabled }
        val renderSky = environmentComponent?.renderSky == true
        val skyColor = environmentComponent?.skyColor.takeIf { renderSky } ?: DEFAULT_SKY_COLOR
        clearColor[0] = skyColor.x; clearColor[1] = skyColor.y; clearColor[2] = skyColor.z

        val camera = cameraManager.camera
        cameraManager.transform.worldMatrix.getTranslation(cameraPosition)
        sceneFrame.begin(scene, camera, cameraPosition, environmentComponent)
        sceneFrame.meshTrails?.update(scene.meshTrails.store, cameraPosition)

        val cmd = RhiContext.require().commandList()
        cmd.beginPass(
            if (useFbo) frameBuffer.sceneTarget else null,
            clear = clear,
            viewport = presentedViewport.of(frameBuffer, useFbo),
        )

        drawQueue.clear()
        culler.begin(camera.projection, camera.view)
        instancing.begin()
        modelRenderer.parts.beginFrame()
        val instanced = if (instancing.enabled) instancedShader() else null
        RenderTraversal.forEachRendered(scene) { go ->
            val transform = go.getComponent<Transform>()?.takeIf { it.enabled }
            if (transform != null) {
                RenderTraversal.forEachMesh(go) { queueMesh(go, it, transform) }
                go.getComponent<SpriteRenderer>()
                    ?.let { if (it.enabled) renderables.add(Renderable2D(it, transform.worldMatrix)) }
            }
        }
        EngineStats.meshesCulled.set(culler.culled)
        queueGroups(drawQueue, instancing.active, instanced)
        drawQueue.sort()
        drawItems(drawQueue, sceneFrame, modelRenderer, instancing)
        drawQueue.clear()

        render2D(camera, renderables, batchShader)
        renderables.clear()
        skyDomeRenderer.render(camera, cameraPosition, scene)
        cmd.endPass()
    }

    /** The colour is the frame's sky colour. */
    private val clearColor = floatArrayOf(0f, 0f, 0f, 1f)
    private val clear = ClearValues(clearColor, 1f)
    private val presentedViewport = PresentedViewport()

    fun destroy() {
        instancing.destroy()
        sceneFrame.destroy()
    }

    private fun queueMesh(go: GameObject, renderComponent: RenderComponent, transform: Transform) {
        val model = renderComponent.model
        val skinned = SkinSource.owner(go, model) != null
        if (!culler.isVisible(model, transform.worldMatrix, skinned)) return
        val reference = renderComponent.material?.shader
        val program = reference?.let(materialShader)
        val trails = sceneFrame.meshTrails?.takeUnless { skinned }
            ?.programFor(go, renderComponent, transform.worldMatrix)
        val item = SceneFrame.DrawItem(go, renderComponent, transform, trails ?: program ?: defaultShader)
        val batched = model != null &&
            instancing.accepts(renderComponent, model, skinned, customProgram = program != null || trails != null)
        when {
            isBlended(renderComponent) ->
                sceneFrame.transparent.add(transparentKey(model, transform.worldMatrix, cameraPosition, center), item)
            batched -> instancing.add(item)
            else -> {
                val programId = if (program == null) 0 else sceneFrame.programId(reference)
                drawQueue.add(sortKeyOf(renderComponent, programId), item)
            }
        }
    }

    private fun render2D(camera: CameraComponent, renderables: List<Renderable2D>, shader: Shader) {
        renderer2D.bindShader(shader)
        renderer2D.bindCamera(camera)
        renderer2D.addAll(renderables)
        renderer2D.render()
        renderer2D.clear()
    }

    companion object {
        /** The largest sort-key program id: instanced groups draw after the default and custom programs. */
        private const val INSTANCED_PROGRAM_ID = 0xFFFF

        val DEFAULT_SKY_COLOR = Vector3f(0.2f, 0.2f, 0.2f)

        /**
         * Far to near by the distance from the camera to the model's bounds centre, or to its origin without bounds.
         */
        internal fun transparentKey(model: `3dModel`?, world: Matrix4f, camera: Vector3f, scratch: Vector3f): Long {
            val bounds = model?.let(ModelBounds::of)?.takeIf { it.radius > 0f }
            if (bounds != null) bounds.toWorld(world, scratch) else world.getTranslation(scratch)
            return TransparentOrder.key(scratch.distanceSquared(camera))
        }

        /** Its effective material is the override or the first part's. */
        fun isBlended(renderComponent: RenderComponent): Boolean {
            val first = renderComponent.model?.mesh?.firstOrNull() ?: return false
            return (renderComponent.material ?: first.material).alphaMode == AlphaMode.BLEND
        }

        internal fun queueGroups(
            queue: DrawQueue<SceneFrame.DrawItem>, groups: List<MeshInstancing.Group>, program: Shader?,
        ) {
            for (i in groups.indices) {
                val group = groups[i]
                val first = group.items[0]
                val grouped = group.items.size > 1
                val key = sortKeyOf(first.renderComponent, if (grouped) INSTANCED_PROGRAM_ID else 0)
                if (grouped && program != null) {
                    queue.add(key, first.copy(program = program, group = group))
                } else {
                    for (m in group.items.indices) queue.add(key, group.items[m])
                }
            }
        }

        private fun sortKeyOf(renderComponent: RenderComponent, programId: Int): Long {
            val parts = renderComponent.model?.mesh
            val first = parts?.firstOrNull() ?: return SortKey.build(false, programId, 0, 0)
            val material = renderComponent.material ?: first.material
            return SortKey.build(false, programId, material.id, first.vaoId)
        }

        /** Shared by the geometry and transparent passes. */
        internal fun drawItems(
            queue: DrawQueue<SceneFrame.DrawItem>,
            frame: SceneFrame,
            modelRenderer: ModelRenderer,
            instancing: MeshInstancing? = null,
        ) {
            var current: Shader? = null
            for (i in 0 until queue.size) {
                val item = queue.itemAt(i)
                val (go, renderComponent, transform) = item
                val program = item.program
                val group = item.group
                if (program !== current) {
                    current?.stop()
                    program.start()
                    frame.prepare(program)
                    current = program
                }
                if (group != null && instancing != null) {
                    instancing.draw(group, program, frame, modelRenderer)
                    continue
                }
                frame.selectObjectLights(program, renderComponent.model, transform)
                modelRenderer.render(
                    transform = SkinSource.transformOf(go, renderComponent.model, transform),
                    renderComponent = renderComponent,
                    shader = program,
                    cameraPosition = frame.cameraPosition,
                    skeletonComponent = SkinSource.skeletonOf(go, renderComponent.model),
                )
            }
            current?.stop()
        }

        /**
         * Only what the shadow pass published this frame: with it off nothing is published, so geometry renders
         * unshadowed with no stale maps.
         */
        internal fun shadowsThisFrame(frame: ShadowFrame?): ShadowFrame? = frame?.takeIf { it.consume() }
    }
}
