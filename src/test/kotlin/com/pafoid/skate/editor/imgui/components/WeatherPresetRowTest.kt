package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.render.ApplyEnvironmentPresetCommand
import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import com.pafoid.skate.engine.core.StringManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import io.mockk.mockk
import org.junit.jupiter.api.Test

class WeatherPresetRowTest {

    @Test
    fun PickingAnotherPreset_RequestsIt_PickingTheActiveOneDoesNothing() {
        val env = EnvironmentComponent()
        val request = env.weatherPresetRequest(EnvironmentPreset.SUNSET)
        assertSame(env, request?.environment)
        assertEquals(EnvironmentPreset.SUNSET, request?.preset)

        ApplyEnvironmentPresetCommand(env, EnvironmentPreset.SUNSET).execute()
        assertNull(env.weatherPresetRequest(EnvironmentPreset.SUNSET))
    }

    @Test
    fun EveryPreset_HasAnEnglishAndFrenchLabel() {
        val keys = EnvironmentPreset.entries.map(EnumLabels::key) + listOf(
            "component.EnvironmentComponent.weatherPreset", "component.EnvironmentComponent.weatherPreset.tooltip",
            "component.EnvironmentComponent.weatherPreset.custom", "command.ApplyEnvironmentPresetCommand",
        )
        for (lang in listOf("en", "fr")) {
            val strings = StringManager(mockk(relaxed = true), lang).apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
            val missing = keys.filterNot(strings::hasString)
            assertTrue(missing.isEmpty(), "missing in $lang: $missing")
        }
    }
}
