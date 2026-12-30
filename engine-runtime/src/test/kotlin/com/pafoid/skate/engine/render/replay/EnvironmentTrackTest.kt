package com.pafoid.skate.engine.render.replay

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.config.FogMode
import com.pafoid.skate.engine.ecs.replay.ReplayEntities
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EnvironmentTrackTest {
    private val environment = EnvironmentComponent()
    private val cycle = DayNightCycleComponent()
    private val scene = Scene("Sky").apply {
        addComponent(environment)
        addComponent(cycle)
        SceneSun.addDefaults(this)
    }
    private val sun = checkNotNull(SceneSun.of(scene))
    private val track = EnvironmentTrack().also { it.allocate(4, ReplayEntities()) }

    private fun tick(steps: Int) =
        repeat(steps) { environment.runtime.step(0.1f, running = true, animateInEditor = false) }

    @Test
    fun Playback_BlendsTimeSunAndWeather_TheShortWayRound() {
        tick(10)
        cycle.timeOfDay = 23f
        environment.windDirection = 350f
        environment.fogDensity = 0.1f
        environment.fogMode = FogMode.LINEAR
        sun.direction.set(0f, -1f, 0f)
        sun.intensity = 1f
        track.capture(scene, 0)
        tick(10)
        cycle.timeOfDay = 1f
        environment.windDirection = 20f
        environment.fogDensity = 0.3f
        environment.fogMode = FogMode.EXP
        sun.direction.set(1f, -1f, 0f)
        sun.intensity = 0f
        track.capture(scene, 1)
        tick(50)

        track.enterReplay(scene)
        track.apply(scene, 0, 1, 0.75f)
        assertEquals(1.75f, environment.runtime.renderTime(), 1e-4f)
        assertEquals(0.5f, cycle.timeOfDay, 1e-4f)
        assertEquals(12.5f, environment.windDirection, 1e-3f)
        assertEquals(0.25f, environment.fogDensity, 1e-5f)
        assertEquals(FogMode.EXP, environment.fogMode)
        assertEquals(Vector3f(0.75f, -1f, 0f), sun.currentDirection)
        assertEquals(0.25f, sun.currentIntensity, 1e-5f)
    }

    @Test
    fun LeavingTheReplay_RestoresTheLiveSky_AndItsClock() {
        environment.snowCover = 0.2f
        environment.renderFog = false
        cycle.isDaytime = false
        track.capture(scene, 0)
        environment.snowCover = 0.9f
        environment.renderFog = true
        environment.skyColor.set(0.1f, 0.2f, 0.3f)
        environment.windDirection = 360f
        cycle.isDaytime = true
        tick(7)
        val live = environment.copy(skyColor = Vector3f(environment.skyColor))
        val clock = environment.runtime.renderTime()

        track.enterReplay(scene)
        track.apply(scene, 0, 0, 0f)
        assertEquals(0.2f, environment.snowCover)
        assertFalse(environment.renderFog)
        assertFalse(cycle.isDaytime)
        track.exitReplay(scene)

        assertEquals(live, environment)
        assertTrue(cycle.isDaytime)
        assertEquals(clock, environment.runtime.renderTime())
    }

    @Test
    fun LeavingTheReplay_KeepsTheSavedLight_AndTheCyclesLight() {
        sun.intensity = 0.3f
        track.capture(scene, 0)
        sun.intensity = 0.7f
        track.enterReplay(scene)
        track.apply(scene, 0, 0, 0f)
        assertEquals(0.3f, sun.currentIntensity)
        assertEquals(0.7f, sun.intensity)
        track.exitReplay(scene)
        assertEquals(0.7f, sun.currentIntensity)
        assertFalse(sun.isDriven)
        assertFalse(environment.isAmbientDriven)

        sun.drive().intensity = 0.1f
        environment.driveAmbient(0.6f)
        track.enterReplay(scene)
        track.apply(scene, 0, 0, 0f)
        track.exitReplay(scene)
        assertEquals(0.1f, sun.currentIntensity)
        assertEquals(0.6f, environment.currentAmbientIntensity)
        assertEquals(0.7f, sun.intensity)
    }

    @Test
    fun Playback_ShowsTheCloudsThatWereThere_AfterTheWindAndTheWeatherChanged() {
        val clouds = CloudLayerComponent(coverage = 0.2f, evolutionSpeed = 0.5f)
        scene.addComponent(clouds)
        val drift = Vector2f()
        val shape = Vector2f()
        fun play(steps: Int) = repeat(steps) {
            tick(1)
            clouds.step(environment, 0.1f, running = true)
        }
        play(10)
        track.capture(scene, 0)
        clouds.motion.at(clouds, environment, drift, shape)
        val then = Vector2f(drift)
        environment.windSpeed = 30f
        clouds.coverage = 0.9f
        play(50)
        clouds.motion.at(clouds, environment, drift, shape)
        val live = Vector2f(drift)

        track.enterReplay(scene)
        track.apply(scene, 0, 0, 0f)
        clouds.motion.at(clouds, environment, drift, shape)
        assertEquals(then, drift)
        assertEquals(Vector2f(then).mul(0.5f), shape)
        assertEquals(0.2f, clouds.coverage)
        track.exitReplay(scene)
        clouds.motion.at(clouds, environment, drift, shape)
        assertEquals(live, drift)
        assertEquals(0.9f, clouds.coverage)
    }

    @Test
    fun SceneWithoutASky_IsLeftAlone() {
        val bare = Scene("Bare")
        track.capture(bare, 0)
        track.enterReplay(bare)
        track.apply(bare, 0, 0, 0f)
        track.exitReplay(bare)
        assertTrue(bare.components.isEmpty())
    }
}
