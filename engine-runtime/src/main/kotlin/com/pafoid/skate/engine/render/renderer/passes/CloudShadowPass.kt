package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.clouds.CloudMarchMaps
import com.pafoid.skate.engine.render.clouds.CloudShadow
import com.pafoid.skate.engine.render.clouds.CloudShadowGrid
import com.pafoid.skate.engine.render.clouds.CloudTier
import com.pafoid.skate.engine.render.clouds.CloudTiers
import com.pafoid.skate.engine.render.clouds.CloudUniforms
import com.pafoid.skate.engine.render.clouds.towards
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.render.renderer.ScreenQuad
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiPipeline
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import org.joml.Vector3f
import org.joml.Vector4f

/**
 * Draws how much sunlight passes the scene's clouds into a small map around the camera, of the same clouds [march] or
 * the flat layer shows, and publishes it in [shadow] for the lit shaders.
 */
class CloudShadowPass(
    private val shader: (CloudTier) -> Shader?,
    private val cameraManager: CameraManager,
    private val march: CloudMarchPass,
    private val shadow: CloudShadow,
    private val device: () -> RhiDevice = RhiContext::require,
) : BaseRenderPass() {

    override val name: String = "CloudShadowPass"
    override val outputs: Set<String> = setOf(RenderResourceIds.CLOUD_SHADOW_MAP)
    override val description: String = "Draws the shadow of the clouds around the camera"

    private var target: RhiRenderTarget? = null
    private val quad = ScreenQuad(device)
    private val pipelines = PipelineCache(PipelineStates.FULLSCREEN, device)
    private val uniforms = CloudUniforms(cameraManager)
    private val grid = CloudShadowGrid()
    private val eye = Vector3f()
    private val toSun = Vector3f()
    private val vec = Vector4f()

    override fun execute(scene: Scene) {
        shadow.reset()
        val sun = SceneSun.of(scene)?.takeIf { it.castShadows }
        val clouds = scene.getComponent<CloudLayerComponent>()?.takeIf { it.castShadows && it.shadowStrength > 0f }
        if (sun == null || clouds == null) return
        val tier = CloudTiers.resolve(clouds, march.graphics(), march.available)
        val maps = if (tier == CloudTier.OFF) null else march.maps(clouds, tier)
        val program = maps?.let { shader(tier) }
        val pipeline = program?.let { pipelines.get(it, quad.get().layout) }
        if (maps == null || pipeline == null || !fit(scene, clouds, sun)) return
        val map = target ?: device().createRenderTarget(MAP).also { target = it }
        draw(map, program, pipeline, clouds, maps)
        shadow.publish(map.colorTexture(0), grid, clouds, uniforms.wind)
    }

    /** False at night: nothing to shade. */
    private fun fit(scene: Scene, clouds: CloudLayerComponent, sun: DirectionalLightComponent): Boolean {
        uniforms.drift(clouds, scene.getComponent<EnvironmentComponent>()?.takeIf { it.enabled })
        cameraManager.transform.worldMatrix.getTranslation(eye)
        grid.fit(eye, towards(sun, toSun), clouds.altitude, uniforms.wind)
        return grid.daylight > 0f
    }

    private fun draw(
        map: RhiRenderTarget, program: Shader, pipeline: RhiPipeline, clouds: CloudLayerComponent, maps: CloudMarchMaps,
    ) {
        val cmd = device().commandList()
        cmd.beginPass(map)
        program.start()
        uniforms.uploadLayer(program, clouds, maps.fade)
        program.uploadVec4f(AREA, vec.set(grid.origin.x, grid.origin.y, CloudShadowGrid.SIDE, 0f))
        program.uploadVec4f(SLANT, vec.set(grid.slant.x, grid.slant.y, grid.path, 0f))
        program.uploadFloat(FOOTPRINT, CloudShadowGrid.TEXEL)
        maps.bind(program, cmd)
        cmd.setPipeline(pipeline)
        cmd.setVertexInput(quad.get())
        cmd.draw(ScreenQuad.VERTICES)
        program.stop()
        cmd.endPass()
    }

    fun destroy() {
        shadow.reset()
        target?.close()
        target = null
        quad.destroy()
        pipelines.close()
    }
}

private val MAP = RenderTargetDesc(
    CloudShadowGrid.TEXELS, CloudShadowGrid.TEXELS, colors = listOf(PixelFormat.R8), depth = null,
    colorSampler = SamplerDesc(Filter.LINEAR, Filter.LINEAR, Wrap.CLAMP_TO_EDGE),
)

private const val AREA = "uShadowArea"
private const val SLANT = "uShadowSlant"
private const val FOOTPRINT = "uFootprint"
