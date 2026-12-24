package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.ecs.config.EnvironmentPreset

/** The part of a [CloudLayerComponent] the weather decides: what presets set and transitions ease. */
data class CloudWeather(val coverage: Float, val density: Float, val cloudType: Float, val altitude: Float) {
    fun applyTo(clouds: CloudLayerComponent) {
        clouds.coverage = coverage
        clouds.density = density
        clouds.cloudType = cloudType
        clouds.altitude = altitude
    }

    companion object {
        fun of(clouds: CloudLayerComponent) =
            CloudWeather(clouds.coverage, clouds.density, clouds.cloudType, clouds.altitude)

        /** Null: the preset leaves the clouds as they are. */
        fun of(preset: EnvironmentPreset): CloudWeather? = when (preset) {
            EnvironmentPreset.CLEAR_DAY -> CloudWeather(0.3f, density = 1f, cloudType = 0.7f, altitude = 1500f)
            EnvironmentPreset.CLOUDY -> CloudWeather(0.75f, density = 1.5f, cloudType = 0.4f, altitude = 1200f)
            EnvironmentPreset.FOGGY -> CloudWeather(0.6f, density = 0.8f, cloudType = 0.1f, altitude = 500f)
            EnvironmentPreset.SUNSET -> CloudWeather(0.4f, density = 1f, cloudType = 1f, altitude = 1500f)
            EnvironmentPreset.NO_FOG -> null
        }
    }
}

/** Eases a cloud layer from one [CloudWeather] to another on the fixed steps of the simulation. */
internal class CloudTransition {
    private var from: CloudWeather? = null
    private var to: CloudWeather? = null
    private var seconds = 0f
    private var steps = 0

    val running: Boolean get() = to != null

    fun start(clouds: CloudLayerComponent, target: CloudWeather, seconds: Float) {
        from = CloudWeather.of(clouds)
        to = target
        this.seconds = seconds
        steps = 0
        if (seconds <= 0f) finish(clouds)
    }

    fun step(clouds: CloudLayerComponent, fixedDt: Float) {
        val start = from
        val end = to
        if (start == null || end == null) return
        steps++
        val elapsed = steps * fixedDt / seconds
        if (elapsed >= 1f) finish(clouds) else blend(clouds, start, end, CloudMath.smoothstep(0f, 1f, elapsed))
    }

    private fun blend(clouds: CloudLayerComponent, start: CloudWeather, end: CloudWeather, eased: Float) {
        fun ease(a: Float, b: Float) = a + (b - a) * eased
        clouds.coverage = ease(start.coverage, end.coverage)
        clouds.density = ease(start.density, end.density)
        clouds.cloudType = ease(start.cloudType, end.cloudType)
        clouds.altitude = ease(start.altitude, end.altitude)
    }

    fun finish(clouds: CloudLayerComponent) {
        to?.applyTo(clouds)
        cancel()
    }

    fun cancel() {
        from = null
        to = null
    }
}
