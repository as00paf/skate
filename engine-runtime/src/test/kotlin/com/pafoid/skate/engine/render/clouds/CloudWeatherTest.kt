package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import com.pafoid.skate.engine.ecs.systems.EnvironmentClockSystem
import org.joml.Vector2f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CloudWeatherTest {
    private val clouds =
        CloudLayerComponent(coverage = 0.3f, density = 1f, windSpeedMultiplier = 1f, evolutionSpeed = 0.5f)
    private val env = EnvironmentComponent(windDirection = 90f, windSpeed = 10f)
    private val scene = Scene("Weather").apply {
        addComponent(env)
        addComponent(clouds)
        isRunning = true
    }
    private val system = EnvironmentClockSystem().also { it.init(scene) }
    private val drift = Vector2f()
    private val shape = Vector2f()

    private fun play(seconds: Float) = repeat(Math.round(seconds / DT)) { system.fixedUpdate(DT) }

    private fun drift(): Vector2f {
        clouds.motion.at(clouds, env, drift, shape)
        return Vector2f(drift)
    }

    private fun assertDrift(x: Float, z: Float) =
        assertTrue(drift().equals(Vector2f(x, z), 0.05f), "expected $x, $z but was $drift")

    @Test
    fun ATransitionToAPreset_EasesTheCloudsThere_AndThenLeavesThemAlone() {
        clouds.applyPreset(EnvironmentPreset.CLEAR_DAY)
        assertFalse(clouds.transitioning)
        val clear = CloudWeather.of(clouds)
        val foggy = checkNotNull(CloudWeather.of(EnvironmentPreset.FOGGY))
        clouds.transitionTo(EnvironmentPreset.FOGGY, seconds = 4f)
        assertEquals(clear, CloudWeather.of(clouds), "nothing jumps")
        var before = clear
        repeat(16) {
            play(0.25f)
            val now = CloudWeather.of(clouds)
            assertTrue(now.coverage > before.coverage && now.altitude < before.altitude, "$before then $now")
            if (it == 7) assertEquals((clear.coverage + foggy.coverage) / 2, now.coverage, 1e-3f)
            before = now
        }
        assertEquals(foggy, CloudWeather.of(clouds))
        assertFalse(clouds.transitioning)
        clouds.coverage = 0.1f
        play(1f)
        assertEquals(0.1f, clouds.coverage)
    }

    @Test
    fun ANewTransition_StartsFromTheCloudsOfNow_WithinTheRanges() {
        clouds.transitionTo(coverage = 1f, density = 2f, seconds = 2f)
        play(1f)
        val now = CloudWeather.of(clouds)
        assertEquals(0.65f, now.coverage, 1e-3f)
        clouds.transitionTo(coverage = -3f, density = 9f, seconds = 1f)
        assertEquals(now, CloudWeather.of(clouds))
        play(1f)
        assertEquals(now.copy(coverage = 0f, density = 2f), CloudWeather.of(clouds))
    }

    @Test
    fun OutsidePlay_TheCloudsChangeAtOnce_AndNoFogKeepsThem() {
        scene.isRunning = false
        clouds.transitionTo(EnvironmentPreset.CLOUDY, seconds = 60f)
        play(DT)
        val cloudy = CloudWeather.of(EnvironmentPreset.CLOUDY)
        assertEquals(cloudy, CloudWeather.of(clouds))
        clouds.applyPreset(EnvironmentPreset.NO_FOG)
        assertEquals(cloudy, CloudWeather.of(clouds))
    }

    @Test
    fun ASteadyWind_CarriesTheClouds_ByItsSpeedTimesTheClock() {
        play(10f)
        assertDrift(100f, 0f)
        assertTrue(shape.equals(Vector2f(50f, 0f), 0.05f))
        play(5f)
        assertDrift(150f, 0f)
    }

    @Test
    fun WhenTheWindTurnsOrRises_TheCloudsGoOnFromWhereTheyAre() {
        play(10f)
        env.windSpeed = 40f
        play(DT)
        assertTrue(drift().x < 102f, "the sky did not jump: $drift")
        env.windDirection = 0f
        play(1f)
        assertEquals(40f, drift().y, 1f)
        assertEquals(100f, drift.x, 2f)
    }

    @Test
    fun PlayStartsOver_WithTheCloudsWhereTheyBegan() {
        play(3f)
        env.windSpeed = 20f
        play(3f)
        scene.isRunning = false
        play(DT)
        scene.isRunning = true
        play(1f)
        assertDrift(20f, 0f)
    }
}

private const val DT = 1f / 64f
