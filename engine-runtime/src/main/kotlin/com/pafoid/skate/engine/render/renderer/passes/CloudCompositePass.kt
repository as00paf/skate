package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.clouds.CloudTextures
import com.pafoid.skate.engine.render.clouds.CloudTier
import com.pafoid.skate.engine.render.clouds.CloudTiers
import com.pafoid.skate.engine.render.clouds.CloudUniforms
import com.pafoid.skate.engine.render.clouds.CloudView
import com.pafoid.skate.engine.render.clouds.weatherOf
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.renderer.ScreenQuad
import com.pafoid.skate.engine.render.rhi.BlitMask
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

/**
 * Draws the scene's [CloudLayerComponent] over the scene with one full-screen quad, as `scene * transmittance +
 * scattered light`: what [march] marched this frame, or the flat layer when there is no volumetric march. A quad at the
 * far plane, depth-tested, covers the sky only; when the camera sees as far as the clouds, a second one reads a copy of
 * the scene depth and covers what stands inside or behind them. The depth test parts the two per sample, so an edge
 * against the sky keeps both. Nothing without the component.
 */
class CloudCompositePass(
    private val shader: () -> Shader?,
    view: CloudView,
    val textures: CloudTextures = CloudTextures(),
    private val march: CloudMarchPass? = null,
    private val layerShader: () -> Shader? = { null },
    private val device: () -> RhiDevice = RhiContext::require,
) : BaseRenderPass() {

    override val name: String = "CloudCompositePass"
    override val inputs: Set<String> =
        setOf(RenderResourceIds.SCENE_COLOR, RenderResourceIds.SCENE_DEPTH, RenderResourceIds.CLOUD_LAYER)
    override val optionalInputs: Set<String> = setOf(RenderResourceIds.CLOUD_LAYER)
    override val outputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR)
    override val description: String = "Composites the cloud layer over the sky"

    /** The project's graphics quality, which picks the tier when the component's quality is Auto. */
    var graphics: () -> PostProcessQuality = { PostProcessConfig.shared.quality }

    /** A project weather map by path; null: the generated one. */
    var weatherTexture: (String) -> RhiTexture? = { null }

    /** What the last frame resolved; OFF without a component. */
    var tier: CloudTier = CloudTier.OFF
        private set

    /** Whether the last frame drew clouds (the textures are ready and the shader is loaded). */
    var drew: Boolean = false
        private set

    private val frameBuffer = view.frameBuffer
    private val cameraManager = view.cameraManager
    private val useFbo = view.useFbo
    private var depthCopy: RhiRenderTarget? = null
    private val quad = ScreenQuad(device)
    private val skyPipelines = PipelineCache(PipelineStates.CLOUDS, device)
    private val scenePipelines = PipelineCache(PipelineStates.CLOUDS_OVER_SCENE, device)
    private val presentedViewport = PresentedViewport()
    private val uniforms = CloudUniforms(cameraManager)

    override fun execute(scene: Scene) {
        drew = false
        val clouds = scene.getComponent<CloudLayerComponent>()
        tier = CloudTiers.resolve(clouds, graphics(), march?.available == true)
        if (clouds == null) return
        when (tier) {
            CloudTier.OFF -> Unit
            CloudTier.FLAT -> drawFlat(scene, clouds)
            CloudTier.VOLUMETRIC -> march?.takeLayer()?.let { drawLayer(scene, clouds, it) }
        }
    }

    private fun drawFlat(scene: Scene, clouds: CloudLayerComponent) {
        val ready = textures.request(clouds.seed)
        val weather = if (ready) weatherOf(clouds, weatherTexture) ?: textures.weather else null
        val shape = textures.detail
        val program = shader()
        val pipeline = program?.takeIf { ready }?.let { skyPipelines.get(it, quad.get().layout) }
        if (weather == null || shape == null || pipeline == null) return
        draw(program, pipeline) { cmd ->
            uniforms.upload(program, scene, clouds, environment(scene), textures.fade())
            program.uploadInt(WEATHER, 0)
            program.uploadInt(SHAPE, 1)
            cmd.setTexture(0, weather)
            cmd.setTexture(1, shape)
        }
    }

    private fun drawLayer(scene: Scene, clouds: CloudLayerComponent, layer: RhiRenderTarget) {
        val program = layerShader() ?: return
        val inScene = useFbo && reaches(clouds)
        val sky = skyPipelines.get(program, quad.get().layout) ?: return
        val overScene = if (inScene) scenePipelines.get(program, quad.get().layout) else null
        val depth = if (overScene != null) copyDepth(device().commandList()) else null
        draw(program, sky, overScene) { cmd ->
            uniforms.upload(program, scene, clouds, environment(scene), fade = 1f)
            program.uploadInt(LAYER, 0)
            program.uploadInt(LAYER_INFO, 1)
            program.uploadInt(Uniforms.SCENE_DEPTH, 2)
            program.uploadInt(DEPTH_CLIP, 0)
            cmd.setTexture(0, layer.colorTexture(0))
            cmd.setTexture(1, layer.colorTexture(1))
            cmd.setTexture(2, depth)
        }
    }

    /** Whether geometry the camera draws can stand inside or beyond the layer. */
    private fun reaches(clouds: CloudLayerComponent): Boolean {
        val height = cameraManager.transform.worldMatrix.m31()
        val gap = maxOf(clouds.altitude - height, height - clouds.altitude - clouds.thickness)
        return cameraManager.camera.farPlane > gap
    }

    private fun environment(scene: Scene): EnvironmentComponent? =
        scene.getComponent<EnvironmentComponent>()?.takeIf { it.enabled }

    private fun draw(
        program: Shader, sky: RhiPipeline, overScene: RhiPipeline? = null, bind: (RhiCommandList) -> Unit,
    ) {
        val cmd = device().commandList()
        cmd.beginPass(
            if (useFbo) frameBuffer.sceneTarget else null,
            viewport = presentedViewport.of(frameBuffer, useFbo),
        )
        program.start()
        bind(cmd)
        cmd.setPipeline(sky)
        cmd.setVertexInput(quad.get())
        cmd.draw(ScreenQuad.VERTICES)
        if (overScene != null) {
            program.uploadInt(DEPTH_CLIP, 1)
            cmd.setPipeline(overScene)
            cmd.draw(ScreenQuad.VERTICES)
        }
        program.stop()
        cmd.endPass()
        drew = true
    }

    private fun copyDepth(cmd: RhiCommandList): RhiTexture? {
        val source = frameBuffer.sceneTarget
        val copy = depthCopy
            ?: device().createRenderTarget(depthDesc(source.width, source.height)).also { depthCopy = it }
        if (copy.width != source.width || copy.height != source.height) copy.resize(source.width, source.height)
        cmd.blit(source, copy, filter = Filter.NEAREST, mask = BlitMask.DEPTH)
        return copy.depthTexture()
    }

    fun destroy() {
        depthCopy?.close()
        depthCopy = null
        quad.destroy()
        skyPipelines.close()
        scenePipelines.close()
        textures.destroy()
    }
}

private fun depthDesc(width: Int, height: Int) = RenderTargetDesc(
    width, height, colors = emptyList(), depth = PixelFormat.DEPTH32F,
    depthSampler = SamplerDesc(Filter.NEAREST, Filter.NEAREST, Wrap.CLAMP_TO_EDGE),
)

private const val WEATHER = "uWeather"
private const val SHAPE = "uShape"
private const val LAYER = "uCloudLayer"
private const val LAYER_INFO = "uCloudInfo"
private const val DEPTH_CLIP = "uDepthClip"
