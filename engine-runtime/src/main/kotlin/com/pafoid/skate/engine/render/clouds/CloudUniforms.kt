package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.DEFAULT_AMBIENT_INTENSITY
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.render.fog.FogUniforms
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Matrix4f
import org.joml.Vector2f
import org.joml.Vector3f

/** Uploads what every cloud shader shares (`cloud_common.glsl`): camera, layer, wind, light and fog. */
internal class CloudUniforms(private val cameraManager: CameraManager) {
    /** The camera and the wind of the last [upload]. */
    val viewProjection = Matrix4f()
    val cameraPosition = Vector3f()
    val wind = Vector2f()

    private val inverseViewProjection = Matrix4f()
    private val sunDirection = Vector3f()
    private val sunColor = Vector3f()
    private val ambient = Vector3f()
    private val evolution = Vector2f()

    /** [fade] eases the clouds in after their textures were made (0 to 1). */
    fun upload(program: Shader, scene: Scene, clouds: CloudLayerComponent, env: EnvironmentComponent?, fade: Float) {
        uploadCamera(program)
        uploadLayer(program, clouds, env)
        program.uploadFloat(FADE, fade)
        uploadLight(program, scene, clouds, env)
        FogUniforms.upload(program, env)
        program.uploadFloat(Uniforms.FOG_SKY_DISTANCE, cameraManager.camera.farPlane)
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
}

private val DEFAULT_SUN = Vector3f(0.3f, 0.8f, 0.2f)
private val DEFAULT_AMBIENT = Vector3f(0.6f, 0.65f, 0.75f)
private const val METRES_PER_KM = 1000f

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
