package com.pafoid.skate.editor.ui.handlers.environment

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.render.ApplyEnvironmentPresetCommand
import com.pafoid.skate.editor.commands.render.WeatherLook
import com.pafoid.skate.editor.events.environment.EnvironmentAction
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EnvironmentActionHandlerTest {

    @Test
    fun `apply preset requested runs one undoable command`() {
        val eventSystem = EventSystem()
        val undoRedoManager = mockk<UndoRedoManager>()
        every { undoRedoManager.executeCommand(any()) } answers { firstArg<Command>().execute() }
        every { undoRedoManager.getUndoCount() } returns 0
        EnvironmentActionHandler(com.pafoid.skate.editor.operations.EditorSession(mockk(relaxed = true), mockk(relaxed = true), undoRedoManager), eventSystem)

        val environment = EnvironmentComponent()
        eventSystem.publish(EnvironmentAction.ApplyPresetRequested(environment, EnvironmentPreset.FOGGY))

        verify(exactly = 1) { undoRedoManager.executeCommand(ofType<ApplyEnvironmentPresetCommand>()) }
        assertEquals(EnvironmentPreset.FOGGY, WeatherLook.activePreset(environment))
    }
}
