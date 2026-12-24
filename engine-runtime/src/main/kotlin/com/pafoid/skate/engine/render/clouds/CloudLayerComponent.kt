package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.ecs.components.AssetRef
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.ecs.components.SceneComponent
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f

/**
 * The scene's cloud layer, on the scene beside the environment. Lit by the scene sun, drifting with the environment's
 * wind; the project's graphics quality picks how it is drawn unless [quality] overrides it.
 */
@Serializable
data class CloudLayerComponent(
    var quality: CloudQuality = CloudQuality.AUTO,
    var seed: Int = DEFAULT_SEED,
    /** An RGBA texture (R coverage, G type, B density) replacing the generated weather map; empty: generated. */
    @AssetRef(AssetFolder.TEXTURES) var weatherMap: String = "",
    @Range(min = 0.0, max = 1.0, step = 0.01) var coverage: Float = DEFAULT_COVERAGE,
    @Range(min = 0.0, max = 2.0, step = 0.01) var density: Float = 1f,
    /** 0 stratus (flat sheets), 1 cumulus (tall heaps). */
    @Range(min = 0.0, max = 1.0, step = 0.01) var cloudType: Float = 0.5f,
    /** Kilometres one repeat of the shape noise covers. */
    @Range(min = 0.5, max = 50.0, step = 0.1) var shapeScale: Float = DEFAULT_SHAPE_SCALE,
    @Range(min = 0.0, max = 1.0, step = 0.01) var detailErosion: Float = DEFAULT_EROSION,
    /** Metres above the ground. */
    @Range(min = 100.0, max = 10_000.0, step = 10.0) var altitude: Float = DEFAULT_ALTITUDE,
    @Range(min = 50.0, max = 5_000.0, step = 10.0) var thickness: Float = DEFAULT_THICKNESS,
    var followWind: Boolean = true,
    @Range(min = 0.0, max = 20.0, step = 0.1) var windSpeedMultiplier: Float = DEFAULT_WIND_MULTIPLIER,
    /** Degrees added to the environment's wind direction. */
    @Range(min = 0.0, max = 360.0, step = 1.0) var windDirectionOffset: Float = 0f,
    /** How fast the shapes change while they drift, as a fraction of the drift speed. */
    @Range(min = 0.0, max = 2.0, step = 0.01) var evolutionSpeed: Float = DEFAULT_EVOLUTION,
    @Range(min = 0.0, max = 4.0, step = 0.01) var sunScattering: Float = 1f,
    @Range(min = 0.0, max = 4.0, step = 0.01) var ambientIntensity: Float = 1f,
    /** Henyey-Greenstein g of the forward lobe: the silver lining towards the sun. */
    @Range(min = 0.0, max = 0.95, step = 0.01) var forwardScattering: Float = DEFAULT_FORWARD,
    @Range(min = 0.0, max = 0.95, step = 0.01) var backScattering: Float = DEFAULT_BACK,
    @Range(min = 0.0, max = 1.0, step = 0.01) var powder: Float = DEFAULT_POWDER,
    @Contextual val absorptionTint: Vector3f = Vector3f(1f, 1f, 1f),
    var castShadows: Boolean = true,
    @Range(min = 0.0, max = 1.0, step = 0.01) var shadowStrength: Float = DEFAULT_SHADOW_STRENGTH,
) : SceneComponent() {

    /** How far the wind has carried the clouds. */
    @Transient
    val motion: CloudMotion = CloudMotion()

    @Transient
    private val transition = CloudTransition()

    /** While a [transitionTo] is under way. */
    val transitioning: Boolean get() = transition.running

    /** The clouds of the weather [preset], at once; NO_FOG leaves them as they are. */
    fun applyPreset(preset: EnvironmentPreset) = transitionTo(preset, seconds = 0f)

    /** Eases the clouds to those of [preset] over [seconds] of game time; NO_FOG leaves them as they are. */
    fun transitionTo(preset: EnvironmentPreset, seconds: Float) {
        CloudWeather.of(preset)?.let { transition.start(this, it, seconds) }
    }

    /**
     * Eases [coverage] (0 to 1) and [density] (0 to 2) over [seconds] of game time, from what they are now. The fields
     * hold the values on the way; the last call wins. Outside Play the clouds change at once.
     */
    fun transitionTo(coverage: Float, density: Float, seconds: Float) {
        val target = CloudWeather.of(this)
            .copy(coverage = coverage.coerceIn(0f, 1f), density = density.coerceIn(0f, MAX_DENSITY))
        transition.start(this, target, seconds)
    }

    /** One fixed step of the simulation, after the clock of [env]. */
    internal fun step(env: EnvironmentComponent?, fixedDt: Float, running: Boolean) {
        if (running) transition.step(this, fixedDt) else transition.finish(this)
        if (env != null) motion.step(this, env)
    }

    override fun reset() {
        transition.cancel()
        val d = CloudLayerComponent()
        quality = d.quality
        seed = d.seed
        weatherMap = d.weatherMap
        coverage = d.coverage
        density = d.density
        cloudType = d.cloudType
        shapeScale = d.shapeScale
        detailErosion = d.detailErosion
        altitude = d.altitude
        thickness = d.thickness
        followWind = d.followWind
        windSpeedMultiplier = d.windSpeedMultiplier
        windDirectionOffset = d.windDirectionOffset
        evolutionSpeed = d.evolutionSpeed
        sunScattering = d.sunScattering
        ambientIntensity = d.ambientIntensity
        forwardScattering = d.forwardScattering
        backScattering = d.backScattering
        powder = d.powder
        absorptionTint.set(d.absorptionTint)
        castShadows = d.castShadows
        shadowStrength = d.shadowStrength
    }
}

private const val MAX_DENSITY = 2f
private const val DEFAULT_SEED = 1337
private const val DEFAULT_COVERAGE = 0.45f
private const val DEFAULT_SHAPE_SCALE = 6f
private const val DEFAULT_EROSION = 0.35f
private const val DEFAULT_ALTITUDE = 1_500f
private const val DEFAULT_THICKNESS = 1_500f
private const val DEFAULT_WIND_MULTIPLIER = 4f
private const val DEFAULT_EVOLUTION = 0.1f
private const val DEFAULT_FORWARD = 0.8f
private const val DEFAULT_BACK = 0.3f
private const val DEFAULT_POWDER = 0.5f
private const val DEFAULT_SHADOW_STRENGTH = 0.6f
