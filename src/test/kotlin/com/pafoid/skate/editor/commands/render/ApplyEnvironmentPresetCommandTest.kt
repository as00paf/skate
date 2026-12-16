package com.pafoid.skate.editor.commands.render

import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import com.pafoid.skate.engine.ecs.config.FogMode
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
        val command = ApplyEnvironmentPresetCommand(env, EnvironmentPreset.FOGGY)
        assertFalse(command.isNoOp)

        command.execute()
        assertEquals(WeatherLook.of(EnvironmentPreset.FOGGY), WeatherLook.of(env))
        assertEquals(EnvironmentPreset.FOGGY, WeatherLook.activePreset(env))

        command.undo()
        assertEquals(before, WeatherLook.of(env))
        assertNull(WeatherLook.activePreset(env))
    }

    @Test
    fun Preset_LeavesWindAndAmbientAlone() {
        val env = EnvironmentComponent(ambientIntensity = 0.9f, windSpeed = 8f)
        ApplyEnvironmentPresetCommand(env, EnvironmentPreset.SUNSET).execute()
        assertEquals(0.9f, env.ambientIntensity)
        assertEquals(8f, env.windSpeed)
    }

    @Test
    fun SamePreset_IsANoOp_EveryPresetIsTellable() {
        val env = EnvironmentComponent()
        EnvironmentPreset.entries.forEach { preset ->
            ApplyEnvironmentPresetCommand(env, preset).execute()
            assertEquals(preset, WeatherLook.activePreset(env), "$preset")
            assertTrue(ApplyEnvironmentPresetCommand(env, preset).isNoOp)
        }
    }

    @Test
    fun HandEditAfterAPreset_ShowsCustom() {
        val env = EnvironmentComponent()
        ApplyEnvironmentPresetCommand(env, EnvironmentPreset.CLOUDY).execute()
        env.fogDensity += 0.01f
        assertNull(WeatherLook.activePreset(env))
    }
}
