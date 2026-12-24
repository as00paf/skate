package com.pafoid.skate.editor.commands.render

import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import com.pafoid.skate.engine.ecs.config.FogMode
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.clouds.CloudWeather
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ApplyEnvironmentPresetCommandTest {

    @Test
    fun Execute_AppliesThePreset_UndoRestoresTheHandMadeSkyAndFog() {
        val env = EnvironmentComponent(skyColor = Vector3f(0.1f, 0.2f, 0.3f), fogColor = Vector3f(0.4f, 0.5f, 0.6f), fogMode = FogMode.LINEAR, fogDensity = 0.5f)
        env.fogHeight = 12f
        env.fogHeightFalloff = 0.7f
        val before = WeatherLook.of(env)
        val command = ApplyEnvironmentPresetCommand(env, null, EnvironmentPreset.FOGGY)
        assertFalse(command.isNoOp)

        command.execute()
        assertEquals(WeatherLook.of(EnvironmentPreset.FOGGY), WeatherLook.of(env))
        assertEquals(EnvironmentPreset.FOGGY, WeatherLook.activePreset(env, null))

        command.undo()
        assertEquals(before, WeatherLook.of(env))
        assertNull(WeatherLook.activePreset(env, null))
    }

    @Test
    fun Preset_LeavesWindAndAmbientAlone() {
        val env = EnvironmentComponent(ambientIntensity = 0.9f, windSpeed = 8f)
        ApplyEnvironmentPresetCommand(env, null, EnvironmentPreset.SUNSET).execute()
        assertEquals(0.9f, env.ambientIntensity)
        assertEquals(8f, env.windSpeed)
    }

    @Test
    fun SamePreset_IsANoOp_EveryPresetIsTellable() {
        val env = EnvironmentComponent()
        EnvironmentPreset.entries.forEach { preset ->
            ApplyEnvironmentPresetCommand(env, null, preset).execute()
            assertEquals(preset, WeatherLook.activePreset(env, null), "$preset")
            assertTrue(ApplyEnvironmentPresetCommand(env, null, preset).isNoOp)
        }
    }

    @Test
    fun Clouds_ChangeWithTheSky_UndoRestoresBoth_NoFogKeepsThem() {
        val env = EnvironmentComponent()
        val clouds = CloudLayerComponent(coverage = 0.9f, density = 0.2f, cloudType = 0.3f, altitude = 700f, seed = 5)
        val sky = WeatherLook.of(env)
        val handMade = clouds.copy()
        val command = ApplyEnvironmentPresetCommand(env, clouds, EnvironmentPreset.SUNSET)

        command.execute()
        assertEquals(CloudWeather.of(EnvironmentPreset.SUNSET), CloudWeather.of(clouds))
        assertEquals(EnvironmentPreset.SUNSET, WeatherLook.activePreset(env, clouds))

        command.undo()
        assertEquals(handMade, clouds)
        assertEquals(sky, WeatherLook.of(env))

        ApplyEnvironmentPresetCommand(env, clouds, EnvironmentPreset.NO_FOG).execute()
        assertEquals(handMade, clouds)
        assertEquals(EnvironmentPreset.NO_FOG, WeatherLook.activePreset(env, clouds))
    }

    @Test
    fun SkyAlreadyOnThePreset_ItsCloudsStillApply() {
        val env = EnvironmentComponent().apply { applyPreset(EnvironmentPreset.CLOUDY) }
        val clouds = CloudLayerComponent()
        assertNull(WeatherLook.activePreset(env, clouds))
        assertFalse(ApplyEnvironmentPresetCommand(env, clouds, EnvironmentPreset.CLOUDY).isNoOp)
    }

    @Test
    fun HandEditAfterAPreset_ShowsCustom() {
        val env = EnvironmentComponent()
        ApplyEnvironmentPresetCommand(env, null, EnvironmentPreset.CLOUDY).execute()
        env.fogDensity += 0.01f
        assertNull(WeatherLook.activePreset(env, null))
    }
}
