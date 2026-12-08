package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.render.rhi.BlitMask
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.engine.environment.OceanRuntime
import com.pafoid.skate.engine.render.water.OceanRenderer
import com.pafoid.skate.engine.render.water.WaterRenderer
import com.pafoid.skate.engine.render.wind.WindUniforms
import com.pafoid.skate.engine.utils.EntityIdEncoder
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Quaternionf
import org.joml.Vector2f
import org.joml.Vector3f

/**
 * Draws [com.pafoid.skate.engine.ecs.components.WaterComponent] surfaces after opaque geometry and before transparent
 * meshes (REN-29 §6.2). It copies the scene colour and depth first ([sceneCopy]), so the water can refract, absorb and
 * reflect (SSR, task 8) what is behind and around it without sampling the target it draws into. Depth is written, so
 * transparent meshes and particles test against the surface. No water: nothing happens, nothing is allocated.
 *
 * Without [useFbo] the scene is drawn straight into the window's back buffer (REN-41), and so is the water. The RHI
 * cannot copy the back buffer (blits read render targets, and the window's depth format is not ours), so the water
 * then samples a 1 × 1 copy cleared to "nothing behind" ([fallbackCopy]): no refraction or screen-space reflections,
 * the body is the absorption colour over the water's own depth, with IBL reflections, waves and lighting as usual.
 *
 * The infinite ocean (REN-29 §6.7, REN-39) draws last, with the OCEAN variant ([oceanShader]) and the same scene copy,
 * cut out inside bounded waters that set `cutsOcean`. An ocean alone is enough for the pass to run.
 *
 * @param ssrSteps screen-space reflection steps from the quality preset (0: IBL reflections only)
 */
class WaterPass(
    private val shader: () -> Shader?,
    private val pickingShader: () -> Shader?,
    private val renderer: WaterRenderer,
    private val frameBuffer: FrameBuffer,
    private val sceneFrame: SceneFrame,
    private val cameraManager: CameraManager,
    private val ssrSteps: () -> Int = { 0 },
    private val debugRenderer: DebugRenderer? = null,
    private val device: () -> RhiDevice = RhiContext::require,
    /** False: the scene is drawn into the back buffer, not [frameBuffer] (see the class comment). */
    private val useFbo: Boolean = true,
    /** `water.glsl` with OCEAN, and with OCEAN + PICKING; null: the ocean is not drawn. */
    private val oceanShader: () -> Shader? = { null },
    private val oceanPickingShader: () -> Shader? = { null },
    val ocean: OceanRenderer = OceanRenderer(device),
) : BaseRenderPass() {

    override val name: String = "WaterPass"
    override val inputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR, RenderResourceIds.SCENE_DEPTH)
    override val outputs: Set<String> =
        setOf(RenderResourceIds.SCENE_COLOR_COPY, RenderResourceIds.SCENE_DEPTH_COPY, RenderResourceIds.SCENE_COLOR, RenderResourceIds.SCENE_DEPTH)
    override val description: String = "Renders water surfaces with refraction, reflections and foam"

    private val draws = ArrayList<WaterRenderer.Draw>()
    private val cuts = ArrayList<OceanRenderer.Cut>()
    private val cameraPosition = Vector3f()
    private val vec2 = Vector2f()
    private val boxCenter = Vector3f()
    private val boxHalf = Vector3f()
    private val boxRotation = Quaternionf()

    /** Copy of the scene colour and depth, created on the first frame with water. */
    var sceneCopy: RhiRenderTarget? = null
        private set

    /** Without [useFbo]: a 1 × 1 copy cleared once to black colour and far depth, created on the first frame with water. */
    var fallbackCopy: RhiRenderTarget? = null
        private set

    private val presentedViewport = PresentedViewport()

    override fun execute(scene: Scene) {
        renderer.collect(scene, draws)
        val oceanComponent = OceanRuntime.find(scene)
        if ((draws.isEmpty() && oceanComponent == null) || !sceneFrame.began) return
        val program = if (draws.isEmpty()) null else shader() ?: return
        val camera = cameraManager.camera
        cameraManager.transform.worldMatrix.getTranslation(cameraPosition)
        val cmd = device().commandList()
        val width: Int
        val height: Int
        val copy: RhiRenderTarget
        if (useFbo) {
            // Scene copy: the water samples it instead of the attachments it draws into
            val target = frameBuffer.target
            width = target.width; height = target.height
            copy = ensureCopy(width, height)
            cmd.blit(target, copy, filter = Filter.NEAREST, mask = BlitMask.COLOR_DEPTH)
            cmd.beginPass(target)
        } else {
            // The back buffer, like the other scene passes; nothing to copy from it (class comment)
            width = frameBuffer.width; height = frameBuffer.height
            copy = ensureFallback()
            cmd.beginPass(null, viewport = presentedViewport.of(width, height))
        }
        val env = sceneFrame.environment
        cmd.setTexture(Uniforms.WATER_SCENE_COLOR_UNIT, copy.colorTexture())
        cmd.setTexture(Uniforms.WATER_SCENE_DEPTH_UNIT, copy.depthTexture())
        val time = env?.runtime?.renderTime() ?: 0f
        if (program != null) drawBounded(program, scene, width, height, env, time)
        if (oceanComponent != null) drawOcean(oceanComponent, scene, width, height, env, time)
        cmd.endPass()
        draws.clear()
    }

    /** The bounded waters, in scene order (REN-29 §6.2). */
    private fun drawBounded(program: Shader, scene: Scene, width: Int, height: Int, env: EnvironmentComponent?, time: Float) {
        val camera = cameraManager.camera
        program.start()
        uploadPass(program, width, height, env)
        val projectionScale = renderer.projectionScale(camera)

        renderer.beginFrame(camera)
        for (draw in draws) {
            val water = draw.water
            renderer.configureWaves(water, env)
            renderer.uploadSurface(program, water, draw.transform, time)
            renderer.uploadMaterial(program, renderer.material(water.material))
            draw.transform.worldMatrix.getTranslation(boxCenter)
            sceneFrame.selectObjectLights(program, boxCenter, 0.5f * kotlin.math.sqrt(water.sizeX * water.sizeX + water.sizeZ * water.sizeZ))
            renderer.drawSurface(program, water, draw.transform, cameraPosition, projectionScale)
            if (debugRenderer != null && SelectionHighlight.stateOf(draw.go, scene) == SelectionHighlight.SELECTED) drawVolume(draw)
        }
        renderer.endFrame()
        program.stop()
    }

    /** The pass uniforms every water program needs: frame lighting, screen, scene copy units, SSR steps, wind. */
    private fun uploadPass(program: Shader, width: Int, height: Int, env: EnvironmentComponent?) {
        val camera = cameraManager.camera
        sceneFrame.prepare(program)
        program.uploadVec2f(Uniforms.WATER_SCREEN, vec2.set(width.toFloat(), height.toFloat()))
        program.uploadVec2f(Uniforms.WATER_NEAR_FAR, vec2.set(camera.nearPlane, camera.farPlane))
        program.uploadInt(Uniforms.WATER_SSR_STEPS, if (useFbo) ssrSteps().coerceIn(0, MAX_SSR_STEPS) else 0)
        program.uploadInt(Uniforms.WATER_SCENE_COLOR, Uniforms.WATER_SCENE_COLOR_UNIT)
        program.uploadInt(Uniforms.WATER_SCENE_DEPTH, Uniforms.WATER_SCENE_DEPTH_UNIT)
        WindUniforms.upload(program, env)
    }

    /** The ocean, after the bounded waters, cut out inside those with `cutsOcean` (REN-29 §6.7). */
    private fun drawOcean(oceanComponent: OceanComponent, scene: Scene, width: Int, height: Int, env: EnvironmentComponent?, time: Float) {
        val program = oceanShader() ?: return
        oceanComponent.runtime.refresh(oceanComponent, OceanRuntime.findTerrain(scene), env)
        program.start()
        uploadPass(program, width, height, env)
        renderer.uploadMaterial(program, renderer.material(oceanComponent.material))
        sceneFrame.selectObjectLights(program, cameraPosition, OCEAN_LIGHT_RADIUS)
        OceanRenderer.cutsOf(draws, cuts)
        ocean.draw(program, oceanComponent, cameraManager.camera, cameraPosition, time, cuts)
        program.stop()
    }

    /** The volume box (surface down to `depth`, plus the wave crest) of a selected water, through the debug pass. */
    private fun drawVolume(draw: WaterRenderer.Draw) {
        val water = draw.water
        val m = draw.transform.worldMatrix
        val crest = renderer.waves.totalAmplitude
        boxCenter.set(m.m30(), m.m31() + (crest - water.depth) * 0.5f, m.m32())
        boxHalf.set(water.sizeX * 0.5f, (water.depth + crest) * 0.5f, water.sizeZ * 0.5f)
        boxRotation.identity().rotateY(WaterRenderer.yawOf(m))
        debugRenderer?.addBox3D(boxCenter, boxRotation, boxHalf, VOLUME_COLOR)
    }

    /** Draws the water surfaces' entity ids into the bound picking target (LOD 2, same waves as the colour pass). */
    fun drawPicking(scene: Scene) {
        val program = pickingShader() ?: return
        // Same targets as the mesh picking: rendered, unlocked, not NonPickable
        draws.clear()
        var pickableOcean: OceanComponent? = null
        val sceneOcean = OceanRuntime.find(scene)
        PickingPass.forEachPickable(scene) { go ->
            go.getComponent<OceanComponent>()?.takeIf { it === sceneOcean }?.let { pickableOcean = it }
            val water = go.getComponent<WaterComponent>()?.takeIf { it.enabled } ?: return@forEachPickable
            val transform = go.getComponent<Transform>()?.takeIf { it.enabled } ?: return@forEachPickable
            draws += WaterRenderer.Draw(go, water, transform)
        }
        pickableOcean?.let { drawOceanPicking(it, scene) }
        if (draws.isEmpty()) return
        val camera = cameraManager.camera
        cameraManager.transform.worldMatrix.getTranslation(cameraPosition)
        program.start()
        program.uploadMat4f(Uniforms.PROJECTION_MATRIX, camera.projection)
        program.uploadMat4f(Uniforms.VIEW_MATRIX, camera.view)
        val env = scene.getComponent<EnvironmentComponent>()?.takeIf { it.enabled }
        val time = env?.runtime?.renderTime() ?: 0f
        renderer.beginFrame(camera)
        for (draw in draws) {
            program.uploadFloat(Uniforms.ENTITY_ID, EntityIdEncoder.encode(draw.go.uId))
            renderer.configureWaves(draw.water, env)
            renderer.uploadSurface(program, draw.water, draw.transform, time)
            renderer.drawSurface(program, draw.water, draw.transform, cameraPosition, 1f, fixedLod = PICKING_LOD)
        }
        program.stop()
        draws.clear()
    }

    /** The ocean's entity id where it is visible (the same mask and cut-outs as the colour pass). */
    private fun drawOceanPicking(oceanComponent: OceanComponent, scene: Scene) {
        val program = oceanPickingShader() ?: return
        val id = oceanComponent.gameObject?.uId ?: return
        val camera = cameraManager.camera
        cameraManager.transform.worldMatrix.getTranslation(cameraPosition)
        val env = scene.getComponent<EnvironmentComponent>()?.takeIf { it.enabled }
        oceanComponent.runtime.refresh(oceanComponent, OceanRuntime.findTerrain(scene), env)
        program.start()
        program.uploadMat4f(Uniforms.PROJECTION_MATRIX, camera.projection)
        program.uploadMat4f(Uniforms.VIEW_MATRIX, camera.view)
        program.uploadFloat(Uniforms.ENTITY_ID, EntityIdEncoder.encode(id))
        OceanRenderer.cutsOf(draws, cuts)
        ocean.draw(program, oceanComponent, camera, cameraPosition, env?.runtime?.renderTime() ?: 0f, cuts)
        program.stop()
    }

    private fun ensureFallback(): RhiRenderTarget = fallbackCopy ?: device().createRenderTarget(copyDesc(1, 1)).also { copy ->
        fallbackCopy = copy
        device().commandList().apply {
            beginPass(copy, clear = NOTHING_BEHIND)
            endPass()
        }
    }

    private fun ensureCopy(width: Int, height: Int): RhiRenderTarget {
        val current = sceneCopy
        if (current == null) return device().createRenderTarget(copyDesc(width, height)).also { sceneCopy = it }
        if (current.width != width || current.height != height) current.resize(width, height)
        return current
    }

    fun destroy() {
        fallbackCopy?.close()
        fallbackCopy = null
        sceneCopy?.close()
        sceneCopy = null
        renderer.destroy()
        ocean.destroy()
    }

    companion object {
        const val MAX_SSR_STEPS = 64
        const val PICKING_LOD = 2

        /** Local lights within this distance of the camera light the ocean. */
        const val OCEAN_LIGHT_RADIUS = 200f
        private val VOLUME_COLOR = Vector3f(0.2f, 0.6f, 1f)

        /** Black colour and far depth: the shader then sees open water of the surface's own depth everywhere. */
        private val NOTHING_BEHIND = ClearValues(floatArrayOf(0f, 0f, 0f, 1f), 1f)

        /** Same formats as the scene target, so the colour and depth blit is a straight copy; clamped, unfiltered depth. */
        fun copyDesc(width: Int, height: Int) = RenderTargetDesc(
            width, height,
            colors = listOf(PixelFormat.RGBA8),
            depth = PixelFormat.DEPTH32F,
            colorSampler = SamplerDesc(Filter.LINEAR, Filter.LINEAR, Wrap.CLAMP_TO_EDGE),
            depthSampler = SamplerDesc(Filter.NEAREST, Filter.NEAREST, Wrap.CLAMP_TO_EDGE),
        )
    }
}
