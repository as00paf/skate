package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.clouds.CloudMarchSettings
import com.pafoid.skate.engine.render.clouds.CloudQuad
import com.pafoid.skate.engine.render.clouds.CloudTextures
import com.pafoid.skate.engine.render.clouds.CloudTier
import com.pafoid.skate.engine.render.clouds.CloudTiers
import com.pafoid.skate.engine.render.clouds.CloudUniforms
import com.pafoid.skate.engine.render.clouds.CloudView
import com.pafoid.skate.engine.render.clouds.CloudVolumeTextures
import com.pafoid.skate.engine.render.clouds.weatherOf
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiCommandList
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiPipeline
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Vector2f

/**
 * Marches the scene's volumetric clouds into its own low-resolution target, which [CloudCompositePass] draws over the
 * scene. Rays stop at the scene depth; without a frame buffer that depth cannot be read, and the composite's depth test
 * keeps the clouds to the sky. Does nothing on the flat tier or without 3D textures.
 */
class CloudMarchPass(
    private val shader: () -> Shader?,
    private val view: CloudView,
    private val textures: CloudTextures,
    private val volume: CloudVolumeTextures = CloudVolumeTextures(),
    private val device: () -> RhiDevice = RhiContext::require,
) : BaseRenderPass() {

    override val name: String = "CloudMarchPass"
    override val inputs: Set<String> = setOf(RenderResourceIds.SCENE_DEPTH)
    override val outputs: Set<String> = setOf(RenderResourceIds.CLOUD_LAYER)
    override val description: String = "Marches the volumetric clouds at a low resolution"

    /** The project's graphics quality: resolution and steps, and the tier when the component's quality is Auto. */
    var graphics: () -> PostProcessQuality = { PostProcessConfig.shared.quality }

    /** A project weather map by path; null: the generated one. */
    var weatherTexture: (String) -> RhiTexture? = { null }

    /** Whether this pass can draw volumetric clouds; the flat layer replaces them otherwise. */
    val available: Boolean get() = isEnabled && device().caps.texture3D

    /** The clouds and how far they are (`cloud_march.glsl`); created by the first volumetric frame. */
    var target: RhiRenderTarget? = null
        private set

    private val frameBuffer = view.frameBuffer
    private var marched = false
    private var noDepth: RhiRenderTarget? = null
    private val quad = CloudQuad(device)
    private val pipelines = PipelineCache(PipelineStates.FULLSCREEN, device)
    private val uniforms = CloudUniforms(view.cameraManager)
    private val texel = Vector2f()

    private class Maps(val weather: RhiTexture, val shape: RhiTexture, val detail: RhiTexture)

    override fun execute(scene: Scene) {
        val clouds = scene.getComponent<CloudLayerComponent>()
        val volumetric = CloudTiers.resolve(clouds, graphics(), available) == CloudTier.VOLUMETRIC
        val maps = if (clouds != null && volumetric) maps(clouds) else null
        val program = shader()
        val pipeline = program?.takeIf { maps != null }?.let { pipelines.get(it, quad.get().layout) }
        marched = clouds != null && maps != null && pipeline != null
        if (clouds != null && maps != null && pipeline != null) march(scene, clouds, maps, program, pipeline)
    }

    private fun march(scene: Scene, clouds: CloudLayerComponent, maps: Maps, program: Shader, pipeline: RhiPipeline) {
        val settings = CloudMarchSettings.of(graphics())
        val cmd = device().commandList()
        val depth = sceneDepth(cmd)
        val out = target(settings)
        cmd.beginPass(out)
        program.start()
        val env = scene.getComponent<EnvironmentComponent>()?.takeIf { it.enabled }
        uniforms.upload(program, scene, clouds, env, minOf(textures.fade(), volume.fade()))
        uploadMarch(program, settings, out)
        cmd.setTexture(WEATHER_UNIT, maps.weather)
        cmd.setTexture(SHAPE_UNIT, maps.shape)
        cmd.setTexture(DETAIL_UNIT, maps.detail)
        cmd.setTexture(DEPTH_UNIT, depth)
        cmd.setPipeline(pipeline)
        cmd.setVertexInput(quad.get())
        cmd.draw(CloudQuad.VERTICES)
        program.stop()
        cmd.endPass()
    }

    /** The clouds marched since the last call; null when there are none to composite. */
    fun takeLayer(): RhiRenderTarget? = target.takeIf { marched }.also { marched = false }

    private fun maps(clouds: CloudLayerComponent): Maps? {
        val ready = textures.request(clouds.seed) and volume.request(clouds.seed)
        val weather = if (ready) weatherOf(clouds, weatherTexture) ?: textures.weather else null
        return weather?.let { w -> volume.shape?.let { s -> volume.detail?.let { d -> Maps(w, s, d) } } }
    }

    private fun uploadMarch(program: Shader, settings: CloudMarchSettings, out: RhiRenderTarget) {
        program.uploadInt(WEATHER, WEATHER_UNIT)
        program.uploadInt(SHAPE, SHAPE_UNIT)
        program.uploadInt(DETAIL, DETAIL_UNIT)
        program.uploadInt(Uniforms.SCENE_DEPTH, DEPTH_UNIT)
        program.uploadVec2f(SCENE_TEXEL, texel.set(1f / frameBuffer.width, 1f / frameBuffer.height))
        program.uploadFloat(PIXEL_ANGLE, 2f / (view.cameraManager.camera.projection.m11() * out.height))
        program.uploadInt(STEPS, settings.steps)
        program.uploadInt(SUN_STEPS, settings.sunSteps)
    }

    private fun sceneDepth(cmd: RhiCommandList): RhiTexture? {
        if (view.useFbo) return frameBuffer.target.depthTexture()
        val empty = noDepth ?: device().createRenderTarget(NO_DEPTH).also {
            noDepth = it
            cmd.beginPass(it, clear = ClearValues.DEPTH)
            cmd.endPass()
        }
        return empty.depthTexture()
    }

    private fun target(settings: CloudMarchSettings): RhiRenderTarget {
        val width = settings.size(frameBuffer.width)
        val height = settings.size(frameBuffer.height)
        val current = target ?: return device().createRenderTarget(layerDesc(width, height)).also { target = it }
        if (current.width != width || current.height != height) current.resize(width, height)
        return current
    }

    fun destroy() {
        target?.close()
        target = null
        marched = false
        noDepth?.close()
        noDepth = null
        quad.destroy()
        pipelines.close()
        volume.destroy()
    }
}

private val TEXELS = SamplerDesc(Filter.NEAREST, Filter.NEAREST, Wrap.CLAMP_TO_EDGE)
private val NO_DEPTH = RenderTargetDesc(
    1, 1, colors = emptyList(), depth = PixelFormat.DEPTH32F, depthSampler = TEXELS,
)

private fun layerDesc(width: Int, height: Int) = RenderTargetDesc(
    width, height, colors = listOf(PixelFormat.RGBA16F, PixelFormat.RGBA16F), depth = null, colorSampler = TEXELS,
)

private const val WEATHER_UNIT = 0
private const val SHAPE_UNIT = 1
private const val DETAIL_UNIT = 2
private const val DEPTH_UNIT = 3
private const val WEATHER = "uWeather"
private const val SHAPE = "uShape"
private const val DETAIL = "uDetail"
private const val SCENE_TEXEL = "uSceneTexel"
private const val PIXEL_ANGLE = "uPixelAngle"
private const val STEPS = "uSteps"
private const val SUN_STEPS = "uSunSteps"
