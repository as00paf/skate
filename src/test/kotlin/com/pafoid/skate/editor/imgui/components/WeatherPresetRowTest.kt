package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.render.ApplyEnvironmentPresetCommand
import com.pafoid.skate.editor.commands.render.WeatherLook
import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.LookOps
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WeatherPresetRowTest {

    @Test
    fun PickingAnotherPreset_RequestsIt_PickingTheActiveOneDoesNothing() {
        val env = EnvironmentComponent()
        val args = env.weatherPresetArgs(EnvironmentPreset.SUNSET)
        assertSame(env, args?.target)
        assertEquals(EnvironmentPreset.SUNSET, args?.preset)

        ApplyEnvironmentPresetCommand(env, EnvironmentPreset.SUNSET).execute()
        assertNull(env.weatherPresetArgs(EnvironmentPreset.SUNSET))
    }

    @Test
    fun PickedPreset_RunsOneUndoableCommand_OnTheSession() {
        val undo = mockk<UndoRedoManager>()
        every { undo.executeCommand(any()) } answers { firstArg<Command>().execute() }
        every { undo.getUndoCount() } returns 0
        val session = EditorSession(mockk(relaxed = true), mockk(relaxed = true), undo)
        val env = EnvironmentComponent()

        session.run(LookOps.applyEnvironmentPreset, requireNotNull(env.weatherPresetArgs(EnvironmentPreset.FOGGY)))

        verify(exactly = 1) { undo.executeCommand(ofType<ApplyEnvironmentPresetCommand>()) }
        assertEquals(EnvironmentPreset.FOGGY, WeatherLook.activePreset(env))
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
