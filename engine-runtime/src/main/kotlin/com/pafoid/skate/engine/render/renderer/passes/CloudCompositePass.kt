package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.DEFAULT_AMBIENT_INTENSITY
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.clouds.CloudMath
import com.pafoid.skate.engine.render.clouds.CloudTextures
import com.pafoid.skate.engine.render.clouds.CloudTier
import com.pafoid.skate.engine.render.clouds.CloudTiers
import com.pafoid.skate.engine.render.data.VertexLayouts
import com.pafoid.skate.engine.render.fog.FogUniforms
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiPipeline
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Matrix4f
import org.joml.Vector2f
import org.joml.Vector3f

/**
 * Composites the scene's [CloudLayerComponent] over the sky: one full-screen quad at the far plane, depth-tested so
 * only pixels nothing was drawn on (the sky) get clouds, blended as `scene * transmittance + scattered light`. Draws
 * the flat layer on every tier until the volumetric march exists; nothing without the component.
 */
class CloudCompositePass(
    private val shader: () -> Shader?,
    private val frameBuffer: FrameBuffer,
    private val cameraManager: CameraManager,
    private val useFbo: Boolean = true,
    val textures: CloudTextures = CloudTextures(),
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

    private var buffer: RhiBuffer? = null
    private var input: RhiVertexInput? = null
    private val pipelines = PipelineCache(PipelineStates.CLOUDS, device)
    private val presentedViewport = PresentedViewport()
    private val viewProjection = Matrix4f()
    private val inverseViewProjection = Matrix4f()
    private val cameraPosition = Vector3f()
    private val sunDirection = Vector3f()
    private val sunColor = Vector3f()
    private val ambient = Vector3f()
    private val wind = Vector2f()
    private val evolution = Vector2f()

    private class Frame(
        val program: Shader,
        val pipeline: RhiPipeline,
        val quad: RhiVertexInput,
        val weather: RhiTexture,
        val detail: RhiTexture,
    )

    override fun execute(scene: Scene) {
        drew = false
        val clouds = scene.getComponent<CloudLayerComponent>()
        tier = CloudTiers.resolve(clouds, graphics())
        val frame = if (clouds != null && tier != CloudTier.OFF) prepare(clouds) else null
        if (clouds != null && frame != null) draw(scene, clouds, frame)
    }

    /** Null until everything the draw needs exists: the generated textures, the shader, the quad. */
    private fun prepare(clouds: CloudLayerComponent): Frame? {
        if (!textures.request(clouds.seed)) return null
        val quad = quad()
        val drawable = shader()?.let { program -> pipelines.get(program, quad.layout)?.let { program to it } }
        val weather = weatherOverride(clouds) ?: textures.weather
        val maps = weather?.let { w -> textures.detail?.let { w to it } }
        return if (drawable != null && maps != null) {
            Frame(drawable.first, drawable.second, quad, maps.first, maps.second)
        } else {
            null
        }
    }

    private fun draw(scene: Scene, clouds: CloudLayerComponent, frame: Frame) {
        val program = frame.program
        val env = scene.getComponent<EnvironmentComponent>()?.takeIf { it.enabled }
        val cmd = device().commandList()
        cmd.beginPass(if (useFbo) frameBuffer.target else null, viewport = presentedViewport.of(frameBuffer, useFbo))
        program.start()
        uploadCamera(program)
        uploadLayer(program, clouds, env)
        uploadLight(program, scene, clouds, env)
        FogUniforms.upload(program, env)
        program.uploadFloat(Uniforms.FOG_SKY_DISTANCE, cameraManager.camera.farPlane)
        program.uploadInt(WEATHER, WEATHER_UNIT)
        program.uploadInt(SHAPE, SHAPE_UNIT)
        cmd.setTexture(WEATHER_UNIT, frame.weather)
        cmd.setTexture(SHAPE_UNIT, frame.detail)
        cmd.setPipeline(frame.pipeline)
        cmd.setVertexInput(frame.quad)
        cmd.draw(QUAD.size / 2)
        program.stop()
        cmd.endPass()
        drew = true
    }

    private fun weatherOverride(clouds: CloudLayerComponent): RhiTexture? {
        val texture = clouds.weatherMap.takeIf { it.isNotBlank() }?.let(weatherTexture)
        if (texture != null && (texture.sampler.wrap != Wrap.REPEAT || texture.sampler.wrapV != Wrap.REPEAT)) {
            texture.setSampler(texture.sampler.copy(wrap = Wrap.REPEAT, wrapV = Wrap.REPEAT))
        }
        return texture
    }

    private fun uploadCamera(program: Shader) {
        val camera = cameraManager.camera
        camera.projection.mul(camera.view, viewProjection).invert(inverseViewProjection)
        program.uploadMat4f(INV_VIEW_PROJ, inverseViewProjection)
        cameraManager.transform.worldMatrix.getTranslation(cameraPosition)
        program.uploadVec3f(Uniforms.CAMERA_POSITION, cameraPosition)
    }

    private fun uploadLayer(program: Shader, clouds: CloudLayerComponent, env: EnvironmentComponent?) {
        program.uploadFloat(GROUND_HEIGHT, 0f)
        program.uploadFloat(PLANET_RADIUS, CloudMath.PLANET_RADIUS)
        program.uploadFloat(ALTITUDE, clouds.altitude)
        program.uploadFloat(THICKNESS, clouds.thickness)
        program.uploadFloat(COVERAGE, clouds.coverage)
        program.uploadFloat(DENSITY, clouds.density)
        program.uploadFloat(CLOUD_TYPE, clouds.cloudType)
        program.uploadFloat(SHAPE_SCALE, clouds.shapeScale * METRES_PER_KM)
        program.uploadFloat(WEATHER_SCALE, CloudMath.WEATHER_SCALE)
        program.uploadFloat(EROSION, clouds.detailErosion)
        program.uploadFloat(FADE, textures.fade())
        program.uploadFloat(FADE_DISTANCE, CloudMath.FADE_DISTANCE)
        val time = env?.runtime?.renderTime() ?: 0f
        val direction = (if (clouds.followWind && env != null) env.windDirection else 0f) + clouds.windDirectionOffset
        val speed = (if (clouds.followWind) env?.windSpeed ?: 0f else 1f) * clouds.windSpeedMultiplier
        val (dx, dz) = CloudMath.windOffset(direction, speed, time)
        program.uploadVec2f(WIND_OFFSET, wind.set(-dx, -dz))
        program.uploadVec2f(EVOLUTION, evolution.set(dx, dz).mul(clouds.evolutionSpeed))
    }

    private fun uploadLight(program: Shader, scene: Scene, clouds: CloudLayerComponent, env: EnvironmentComponent?) {
        val sun = SceneSun.of(scene)
        if (sun != null) {
            sunDirection.set(sun.direction).negate()
            if (sunDirection.lengthSquared() < 1e-8f) sunDirection.set(DEFAULT_SUN) else sunDirection.normalize()
            sunColor.set(sun.color).mul(sun.intensity)
        } else {
            sunDirection.set(DEFAULT_SUN).normalize()
            sunColor.set(1f)
        }
        program.uploadVec3f(SUN_DIR, sunDirection)
        program.uploadVec3f(SUN_COLOR, sunColor)
        program.uploadFloat(SUN_SCATTERING, clouds.sunScattering)
        if (env != null) {
            val level = env.ambientIntensity / DEFAULT_AMBIENT_INTENSITY
            ambient.set(env.skyColor).add(1f, 1f, 1f).mul(0.5f).mul(env.ambientColor).mul(level)
        } else {
            ambient.set(DEFAULT_AMBIENT)
        }
        program.uploadVec3f(AMBIENT_COLOR, ambient.mul(clouds.ambientIntensity))
        program.uploadFloat(FORWARD_G, clouds.forwardScattering)
        program.uploadFloat(BACK_G, clouds.backScattering)
        program.uploadFloat(POWDER, clouds.powder)
        program.uploadVec3f(TINT, clouds.absorptionTint)
    }

    private fun quad(): RhiVertexInput {
        input?.let { return it }
        val d = device()
        val vertices = d.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, QUAD)
        buffer = vertices
        val layout = d.createVertexLayout(VertexLayouts.FULLSCREEN_2D)
        return d.createVertexInput(layout, listOf(vertices)).also { input = it }
    }

    fun destroy() {
        input?.close()
        buffer?.close()
        input = null
        buffer = null
        pipelines.close()
        textures.destroy()
    }
}

private val QUAD = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f, -1f, 1f)
private val DEFAULT_SUN = Vector3f(0.3f, 0.8f, 0.2f)
private val DEFAULT_AMBIENT = Vector3f(0.6f, 0.65f, 0.75f)
private const val METRES_PER_KM = 1000f
private const val WEATHER_UNIT = 0
private const val SHAPE_UNIT = 1

private const val WEATHER = "uWeather"
private const val SHAPE = "uShape"
private const val INV_VIEW_PROJ = "uInvViewProj"
private const val GROUND_HEIGHT = "uGroundHeight"
private const val PLANET_RADIUS = "uPlanetRadius"
private const val ALTITUDE = "uAltitude"
private const val THICKNESS = "uThickness"
private const val COVERAGE = "uCoverage"
private const val DENSITY = "uDensity"
private const val CLOUD_TYPE = "uCloudType"
private const val SHAPE_SCALE = "uShapeScale"
private const val WEATHER_SCALE = "uWeatherScale"
private const val EROSION = "uErosion"
private const val WIND_OFFSET = "uWindOffset"
private const val EVOLUTION = "uEvolution"
private const val SUN_DIR = "uSunDir"
private const val SUN_COLOR = "uSunColor"
private const val SUN_SCATTERING = "uSunScattering"
private const val AMBIENT_COLOR = "uAmbientColor"
private const val FORWARD_G = "uForwardG"
private const val BACK_G = "uBackG"
private const val POWDER = "uPowder"
private const val TINT = "uTint"
private const val FADE = "uFade"
private const val FADE_DISTANCE = "uFadeDistance"
