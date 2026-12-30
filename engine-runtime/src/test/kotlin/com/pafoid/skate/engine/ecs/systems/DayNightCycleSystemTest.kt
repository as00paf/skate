package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.DEFAULT_AMBIENT_INTENSITY
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.asin

class DayNightCycleSystemTest {
    private val eps = 1e-4f

    private fun scene(time: Float): Scene = SceneSun.addDefaults(Scene("S")).also {
        it.requireComponent<DayNightCycleComponent>().timeOfDay = time
    }

    private fun run(scene: Scene, dt: Float) = DayNightCycleSystem().also { it.init(scene) }.update(dt)

    @Test
    fun editMode_TimeStaysButTheSunFollowsIt() {
        val scene = scene(9f)
        run(scene, 10f)
        val cycle = scene.requireComponent<DayNightCycleComponent>()
        assertEquals(9f, cycle.timeOfDay, eps, "time only advances in Play")
        val sun = SceneSun.of(scene).orFail()
        assertEquals(sunDirection(9f, Vector3f()), sun.currentDirection)
        assertEquals(1f, sun.currentIntensity, eps)
    }

    @Test
    fun play_AdvancesTimeAndMovesTheSun() {
        val scene = scene(12f)
        scene.isRunning = true
        val cycle = scene.requireComponent<DayNightCycleComponent>()
        run(scene, cycle.dayDuration / 4f) // a quarter day = 6 hours
        assertEquals(18f, cycle.timeOfDay, 1e-3f)
        assertEquals(sunDirection(cycle.timeOfDay, Vector3f()), SceneSun.of(scene).orFail().currentDirection)
    }

    @Test
    fun play_TimeScaleSetsTheSpeedOfTheClock() {
        fun hourAfterThreeHours(timeScale: Float, start: Float): Float {
            val scene = scene(start)
            scene.isRunning = true
            val cycle = scene.requireComponent<DayNightCycleComponent>()
            cycle.timeScale = timeScale
            run(scene, cycle.dayDuration / 8f)
            assertEquals(sunDirection(cycle.timeOfDay, Vector3f()), SceneSun.of(scene).orFail().currentDirection)
            return cycle.timeOfDay
        }
        assertEquals(12f, hourAfterThreeHours(0f, start = 12f), "0 stops the clock")
        assertEquals(15f, hourAfterThreeHours(1f, start = 12f), 1e-3f)
        assertEquals(18f, hourAfterThreeHours(2f, start = 12f), 1e-3f)
        assertEquals(22f, hourAfterThreeHours(-1f, start = 1f), 1e-3f, "a negative scale runs back past midnight")
    }

    @Test
    fun sunDirection_NoonIsHighButNotStraightDown_HorizonAtSixAndEighteen() {
        val noon = sunDirection(12f, Vector3f())
        assertEquals(1f, noon.length(), eps)
        val elevation = Math.toDegrees(asin(-noon.y.toDouble())).toFloat()
        assertEquals(90f - SUN_ARC_TILT_DEGREES, elevation, 0.01f)
        assertTrue(abs(sunDirection(6f, Vector3f()).y) < eps)
        assertTrue(abs(sunDirection(18f, Vector3f()).y) < eps)
        assertTrue(sunDirection(0f, Vector3f()).y > 0f, "below the horizon at midnight")
        val rise = sunDirection(6f, Vector3f())
        assertEquals(-1f, rise.dot(sunDirection(18f, Vector3f())), eps, "rises and sets on opposite sides")
        assertTrue(noon.x < -0.3f && noon.z < -0.3f, "noon light falls back-left like the default light (-1, -1, -1): $noon")
    }

    @Test
    fun daylight_RampsAtDawnAndDusk() {
        assertEquals(0f, daylight(3f), eps)
        assertEquals(0.5f, daylight(6f), eps)
        assertEquals(1f, daylight(12f), eps)
        assertEquals(0.5f, daylight(18f), eps)
        assertEquals(0f, daylight(22f), eps)
    }

    @Test
    fun night_SunOffAndAmbientDarker() {
        val night = scene(23f)
        run(night, 0f)
        val day = scene(12f)
        run(day, 0f)
        assertEquals(0f, SceneSun.of(night).orFail().currentIntensity, eps)
        val nightAmbient = night.requireComponent<EnvironmentComponent>().ambient(Vector3f())
        val dayAmbient = day.requireComponent<EnvironmentComponent>().ambient(Vector3f())
        val cycle = DayNightCycleComponent()
        assertEquals(cycle.nightAmbient, nightAmbient)
        assertEquals(cycle.dayAmbient, dayAmbient)
    }

    @Test
    fun autoAmbientOff_LeavesTheEnvironmentAlone() {
        val scene = scene(23f)
        scene.requireComponent<DayNightCycleComponent>().autoAmbient = false
        run(scene, 0f)
        val env = scene.requireComponent<EnvironmentComponent>()
        assertEquals(Vector3f(1f, 1f, 1f), env.currentAmbientColor)
        assertEquals(DEFAULT_AMBIENT_INTENSITY, env.currentAmbientIntensity, eps)
    }

    @Test
    fun turningTheCycleOff_BringsBackTheSavedLight() {
        val scene = scene(23f)
        val sun = SceneSun.of(scene).orFail()
        val env = scene.requireComponent<EnvironmentComponent>()
        sun.color.set(0.9f, 0.1f, 0.2f)
        env.ambientColor.set(0.2f, 0.4f, 0.8f)
        run(scene, 0f)
        assertEquals(0f, sun.currentIntensity, eps)
        assertEquals(DayNightCycleComponent().nightAmbient, env.currentAmbientColor)

        scene.requireComponent<DayNightCycleComponent>().enabled = false
        run(scene, 0f)
        assertEquals(Vector3f(-1f, -1f, -1f), sun.currentDirection)
        assertEquals(Vector3f(0.9f, 0.1f, 0.2f), sun.currentColor)
        assertEquals(1f, sun.currentIntensity, eps)
        assertEquals(Vector3f(0.2f, 0.4f, 0.8f).mul(DEFAULT_AMBIENT_INTENSITY), env.ambient(Vector3f()))
    }
}
