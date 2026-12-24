package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.clouds.CloudFrame
import com.pafoid.skate.engine.render.clouds.CloudHistories
import com.pafoid.skate.engine.render.clouds.CloudHistory
import com.pafoid.skate.engine.render.clouds.CloudJitter
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.clouds.CloudMarchSettings
import com.pafoid.skate.engine.render.clouds.CloudQuad
import com.pafoid.skate.engine.render.clouds.CloudResolve
import com.pafoid.skate.engine.render.clouds.CloudTextures
import com.pafoid.skate.engine.render.clouds.CloudTier
import com.pafoid.skate.engine.render.clouds.CloudTiers
import com.pafoid.skate.engine.render.clouds.CloudUniforms
import com.pafoid.skate.engine.render.clouds.CloudView
import com.pafoid.skate.engine.render.clouds.CloudVolumeTextures
import com.pafoid.skate.engine.render.clouds.cloudTargetDesc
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
import org.joml.Vector4f

/**
 * Marches the scene's volumetric clouds at a low resolution, one texel of each 2x2 block a frame, and gathers them over
 * the frames of each camera; [CloudCompositePass] draws the result over the scene. Rays stop at the scene depth;
 * without a frame buffer that depth cannot be read, and the composite's depth test keeps the clouds to the sky. Does
 * nothing on the flat tier or without 3D textures.
 */
class CloudMarchPass(
    private val shader: () -> Shader?,
    resolveShader: () -> Shader?,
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

    /**
     * Draws every frame from scratch, with as many marches as a still view gathers and with the noise textures made
     * (both layers wait for them): a frame does not depend on the ones before it. For captures.
     */
    var settled = false
        set(value) {
            field = value
            textures.settled = value
            volume.settled = value
        }

    /** The clouds and how far they are (`cloud_resolve.glsl`) of the camera drawn last. */
    var target: RhiRenderTarget? = null
        private set

    private val frameBuffer = view.frameBuffer
    private var marched = false
    private var noDepth: RhiRenderTarget? = null
    private val quad = CloudQuad(device)
    private val pipelines = PipelineCache(PipelineStates.FULLSCREEN, device)
    private val resolve = CloudResolve(resolveShader, quad, device)
    private val uniforms = CloudUniforms(view.cameraManager)
    private val histories = CloudHistories(device)
    private var sample: RhiRenderTarget? = null
    private val now = CloudFrame()
    private val texel = Vector2f()
    private val ray = Vector4f()

    private class Maps(val weather: RhiTexture, val shape: RhiTexture, val detail: RhiTexture)

    private class Work(
        val settings: CloudMarchSettings,
        val history: CloudHistory,
        val sample: RhiRenderTarget,
        val depth: RhiTexture?,
    )

    override fun execute(scene: Scene) {
        val clouds = scene.getComponent<CloudLayerComponent>()
        val volumetric = CloudTiers.resolve(clouds, graphics(), available) == CloudTier.VOLUMETRIC
        val maps = if (clouds != null && volumetric) maps(clouds) else null
        val program = shader()
        val ready = maps != null && resolve.ready()
        val pipeline = program?.takeIf { ready }?.let { pipelines.get(it, quad.get().layout) }
        marched = clouds != null && maps != null && pipeline != null
        if (clouds != null && maps != null && pipeline != null) draw(scene, clouds, maps, program, pipeline)
    }

    private fun draw(scene: Scene, clouds: CloudLayerComponent, maps: Maps, program: Shader, pipeline: RhiPipeline) {
        val env = scene.getComponent<EnvironmentComponent>()?.takeIf { it.enabled }
        val fade = minOf(textures.fade(), volume.fade())
        resolve.upload { uniforms.upload(it, scene, clouds, env, fade) }
        program.start()
        uniforms.upload(program, scene, clouds, env, fade)
        now.set(uniforms, view.cameraManager.camera, clouds, env?.runtime?.renderTime() ?: 0f)

        val cmd = device().commandList()
        val work = work(cmd)
        repeat(if (settled) SETTLED_MARCHES else if (work.history.valid) 1 else CloudJitter.PHASES) {
            march(cmd, work, maps, program, pipeline)
            resolve.draw(cmd, work.history, now, work.sample, work.depth)
            work.history.advance(now)
        }
        target = work.history.layer
    }

    private fun work(cmd: RhiCommandList): Work {
        val settings = CloudMarchSettings.of(graphics())
        val width = settings.size(frameBuffer.width)
        val height = settings.size(frameBuffer.height)
        val history = histories.of(view.cameraManager.camera)
        if (settled) history.reset()
        history.begin(now, width, height)
        return Work(settings, history, sample(width, height), sceneDepth(cmd))
    }

    private fun march(cmd: RhiCommandList, work: Work, maps: Maps, program: Shader, pipeline: RhiPipeline) {
        cmd.beginPass(work.sample)
        program.start()
        uploadMarch(program, work)
        cmd.setTexture(WEATHER_UNIT, maps.weather)
        cmd.setTexture(SHAPE_UNIT, maps.shape)
        cmd.setTexture(DETAIL_UNIT, maps.detail)
        cmd.setTexture(DEPTH_UNIT, work.depth)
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

    private fun uploadMarch(program: Shader, work: Work) {
        program.uploadInt(WEATHER, WEATHER_UNIT)
        program.uploadInt(SHAPE, SHAPE_UNIT)
        program.uploadInt(DETAIL, DETAIL_UNIT)
        program.uploadInt(Uniforms.SCENE_DEPTH, DEPTH_UNIT)
        val march = work.history.marches
        val width = work.history.next.width.toFloat()
        val height = work.history.next.height.toFloat()
        program.uploadVec2f(SCENE_TEXEL, texel.set(0.5f / width, 0.5f / height))
        ray.set(
            CloudJitter.BLOCK * work.sample.width / width, CloudJitter.BLOCK * work.sample.height / height,
            (CloudJitter.x(march) - 0.5f) / width, (CloudJitter.y(march) - 0.5f) / height,
        )
        program.uploadVec4f(RAY, ray)
        program.uploadFloat(JITTER, CloudJitter.start(march))
        program.uploadFloat(PIXEL_ANGLE, 2f / (view.cameraManager.camera.projection.m11() * height))
        program.uploadInt(STEPS, work.settings.steps)
        program.uploadInt(SUN_STEPS, work.settings.sunSteps)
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

    /** What one march draws: one texel for each 2x2 of a [width] x [height] layer. */
    private fun sample(width: Int, height: Int): RhiRenderTarget {
        val w = (width + 1) / CloudJitter.BLOCK
        val h = (height + 1) / CloudJitter.BLOCK
        val current = sample ?: return device().createRenderTarget(cloudTargetDesc(w, h)).also { sample = it }
        if (current.width != w || current.height != h) current.resize(w, h)
        return current
    }

    fun destroy() {
        histories.close()
        target = null
        sample?.close()
        sample = null
        marched = false
        noDepth?.close()
        noDepth = null
        quad.destroy()
        pipelines.close()
        resolve.close()
        volume.destroy()
    }
}

private val TEXELS = SamplerDesc(Filter.NEAREST, Filter.NEAREST, Wrap.CLAMP_TO_EDGE)
private val NO_DEPTH = RenderTargetDesc(
    1, 1, colors = emptyList(), depth = PixelFormat.DEPTH32F, depthSampler = TEXELS,
)

/** As many samples as `cloud_resolve.glsl` averages in a texel, of each texel. */
private const val SETTLED_MARCHES = 8 * CloudJitter.PHASES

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
private const val RAY = "uRay"
private const val JITTER = "uJitter"
