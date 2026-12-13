package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import com.pafoid.skate.engine.ecs.config.FogCycle
import com.pafoid.skate.engine.ecs.config.FogMode
import com.pafoid.skate.engine.environment.EnvironmentClock
import com.pafoid.skate.engine.environment.WindField
import kotlinx.serialization.Transient
import kotlinx.serialization.Contextual
import com.pafoid.skate.engine.terrain.surface.TrailDecay
import kotlinx.serialization.Serializable
import org.joml.Vector3f

@Serializable
data class EnvironmentComponent(
    @Contextual
    val skyColor: Vector3f = Vector3f(0.6f, 0.7f, 0.9f),
    @Contextual
    val skyTint: Vector3f = Vector3f(1.0f, 1.0f, 1.0f),
    var skyExposure: Float = 1.0f,
    var skyRotation: Float = 0.0f,
    var skyTexture: Texture? = null,
    @Contextual
    val fogColor: Vector3f = Vector3f(0.8f, 0.8f, 0.8f),
    /** LINEAR uses [fogStart]..[fogEnd], EXP/EXP2 use [fogDensity]. */
    var fogMode: FogMode = FogMode.EXP2,
    /** Per-metre density for EXP/EXP2; 0 means no fog. */
    var fogDensity: Float = 0.0f,
    /** LINEAR: distance (m) where fog starts. */
    var fogStart: Float = 10f,
    /** LINEAR: distance (m) where fog is full. */
    var fogEnd: Float = 150f,
    /** Height fog: world height (m) at and below which the fog is at full density. */
    var fogHeight: Float = 0f,
    /** Height fog: how fast the fog thins above [fogHeight] (per metre); 0 = uniform fog, no height effect. */
    var fogHeightFalloff: Float = 0f,
    var renderSky: Boolean = true,
    var renderFog: Boolean = true,
    /** Uniform light with no position; [DayNightCycleComponent.autoAmbient] drives it. */
    @Contextual
    val ambientColor: Vector3f = Vector3f(1f, 1f, 1f),
    var ambientIntensity: Float = DEFAULT_AMBIENT_INTENSITY,
    /** Image-based specular; 0 turns reflections off. */
    var reflectionIntensity: Float = 1f,
    /** Image-based diffuse, on top of the ambient light. */
    var skyLightIntensity: Float = DEFAULT_SKY_LIGHT_INTENSITY,
    @GameObjectRef var fogCycleButton: String = "",
    /** Yaw in degrees the wind blows towards (0° = +Z, 90° = +X). */
    @Range(min = 0.0, max = 360.0, step = 1.0) var windDirection: Float = DEFAULT_WIND_DIRECTION,
    /** Wind speed in m/s; 0 disables wind. Presets: calm 0.5, breeze 3, strong 8, storm 16 ([WindField]). */
    @Range(min = 0.0, max = WindField.MAX_SPEED_D, step = 0.1) var windSpeed: Float = DEFAULT_WIND_SPEED,
    /** Gust amplitude relative to [windSpeed], 0..1 (above 1 a gust would reverse the wind). */
    @Range(min = 0.0, max = 1.0, step = 0.01) var windGustStrength: Float = DEFAULT_WIND_GUST_STRENGTH,
    /** Gust front wavelength in metres (0 = no gusts); gusts travel along the wind at [windSpeed]. */
    @Range(min = 0.0, max = WindField.MAX_GUST_SCALE_D, step = 0.5) var windGustScale: Float = DEFAULT_WIND_GUST_SCALE,
    @Range(min = 0.0, max = 1.0, step = 0.01) var windTurbulence: Float = DEFAULT_WIND_TURBULENCE,
    var animateInEditor: Boolean = true,
    @GameObjectRef var windCycleButton: String = "",
    /** By surface (sand fills in, snow stays), never, or fast. */
    var trailDecay: TrailDecay = TrailDecay.SURFACE,
    /**
     * 0 none, 1 snowed in. Snow settles on high, flat terrain first and comes down to the terrain's origin height as
     * the cover rises.
     */
    @Range(min = 0.0, max = 1.0, step = 0.01) var snowCover: Float = 0f,
    var freshSnowResetsTrails: Boolean = false,
    var streamingStatsOverlay: Boolean = false,
) : SceneComponent() {

    @Transient
    val runtime: EnvironmentClock = EnvironmentClock()

    @Transient
    private val windField = WindField()

    /** This environment's wind as a [WindField] (one instance, refreshed from the fields on each call). */
    fun wind(): WindField = windField.set(windDirection, windSpeed, windGustStrength, windGustScale, windTurbulence)

    override fun reset() {
        skyColor.set(0.6f, 0.7f, 0.9f)
        skyTint.set(1.0f, 1.0f, 1.0f)
        skyExposure = 1.0f
        skyRotation = 0.0f
        fogColor.set(0.8f, 0.8f, 0.8f)
        fogMode = FogMode.EXP2
        fogDensity = 0.0f
        fogStart = 10f
        fogEnd = 150f
        fogHeight = 0f
        fogHeightFalloff = 0f
        renderSky = true
        renderFog = true
        ambientColor.set(1f, 1f, 1f)
        ambientIntensity = DEFAULT_AMBIENT_INTENSITY
        reflectionIntensity = 1f
        skyLightIntensity = DEFAULT_SKY_LIGHT_INTENSITY
        windDirection = DEFAULT_WIND_DIRECTION
        windSpeed = DEFAULT_WIND_SPEED
        windGustStrength = DEFAULT_WIND_GUST_STRENGTH
        windGustScale = DEFAULT_WIND_GUST_SCALE
        windTurbulence = DEFAULT_WIND_TURBULENCE
        animateInEditor = true
        trailDecay = TrailDecay.SURFACE
        snowCover = 0f
        freshSnowResetsTrails = false
        streamingStatsOverlay = false
        runtime.reset()
    }

    fun ambient(out: Vector3f): Vector3f = out.set(ambientColor).mul(ambientIntensity)

    fun applyPreset(preset: EnvironmentPreset) {
        when (preset) {
            EnvironmentPreset.CLEAR_DAY -> {
                skyColor.set(0.6f, 0.7f, 0.9f)
                fog(0.6f, 0.7f, 0.9f, FogMode.EXP2, density = 0.004f, falloff = 0.02f)
            }

            EnvironmentPreset.CLOUDY -> {
                skyColor.set(0.5f, 0.5f, 0.5f)
                fog(0.7f, 0.7f, 0.7f, FogMode.EXP, density = 0.01f)
            }

            EnvironmentPreset.FOGGY -> {
                skyColor.set(0.7f, 0.7f, 0.7f)
                fog(0.8f, 0.8f, 0.8f, FogMode.EXP2, density = 0.04f, falloff = 0.15f)
            }

            EnvironmentPreset.SUNSET -> {
                skyColor.set(0.9f, 0.5f, 0.3f)
                fog(0.8f, 0.6f, 0.5f, FogMode.EXP2, density = 0.006f, falloff = 0.03f)
            }

            EnvironmentPreset.NO_FOG -> {
                skyColor.set(0.6f, 0.7f, 0.9f)
                fog(0.8f, 0.8f, 0.8f, FogMode.EXP2, density = 0f)
            }
        }
    }

    private fun fog(r: Float, g: Float, b: Float, mode: FogMode, density: Float, falloff: Float = 0f) {
        fogColor.set(r, g, b)
        fogMode = mode
        fogDensity = density
        fogHeight = 0f
        fogHeightFalloff = falloff
    }
}

const val DEFAULT_AMBIENT_INTENSITY = 0.25f
const val DEFAULT_SKY_LIGHT_INTENSITY = 0.35f
const val DEFAULT_WIND_DIRECTION = 45f
const val DEFAULT_WIND_SPEED = WindField.BREEZE
const val DEFAULT_WIND_GUST_STRENGTH = 0.4f
const val DEFAULT_WIND_GUST_SCALE = 20f
const val DEFAULT_WIND_TURBULENCE = 0.3f
