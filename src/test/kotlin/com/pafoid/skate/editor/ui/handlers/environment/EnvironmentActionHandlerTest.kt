package com.pafoid.skate.editor.ui.handlers.environment

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.render.ApplyEnvironmentPresetCommand
import com.pafoid.skate.editor.commands.render.WeatherLook
import com.pafoid.skate.editor.events.environment.EnvironmentAction
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EnvironmentActionHandlerTest {

    @Test
    fun `set sun direction requested executes through undo manager and updates config`() {
        val eventSystem = EventSystem()
        val undoRedoManager = mockk<UndoRedoManager>()
        every { undoRedoManager.executeCommand(any()) } answers {
            firstArg<Command>().execute()
        }
        every { undoRedoManager.getUndoCount() } returns 0
        val handler = EnvironmentActionHandler(com.pafoid.skate.editor.operations.EditorSession(mockk(relaxed = true), mockk(relaxed = true), undoRedoManager), eventSystem)

        val lightConfig = DirectionalLightComponent(direction = Vector3f(0f, -1f, 0f))
        eventSystem.publish(
            EnvironmentAction.SetSunDirectionRequested(
                lightConfig = lightConfig,
                oldValue = Vector3f(0f, -1f, 0f),
                newValue = Vector3f(1f, -1f, 0f).normalize(),
            )
        )

        verify(exactly = 1) { undoRedoManager.executeCommand(any()) }
        assertEquals(Vector3f(1f, -1f, 0f).normalize().x, lightConfig.direction.x, 0.0001f)
        assertEquals(Vector3f(1f, -1f, 0f).normalize().y, lightConfig.direction.y, 0.0001f)
        assertEquals(Vector3f(1f, -1f, 0f).normalize().z, lightConfig.direction.z, 0.0001f)
    }

    @Test
    fun `set ambient light and intensity requested execute through command flow`() {
        val eventSystem = EventSystem()
        val undoRedoManager = mockk<UndoRedoManager>()
        every { undoRedoManager.executeCommand(any()) } answers {
            firstArg<Command>().execute()
        }
        every { undoRedoManager.getUndoCount() } returns 0
        val handler = EnvironmentActionHandler(com.pafoid.skate.editor.operations.EditorSession(mockk(relaxed = true), mockk(relaxed = true), undoRedoManager), eventSystem)

        val lightingState = EnvironmentComponent(ambientColor = Vector3f(0.2f, 0.2f, 0.2f), ambientIntensity = 0.5f)

        eventSystem.publish(
            EnvironmentAction.SetAmbientLightRequested(
                environment = lightingState,
                oldValue = Vector3f(0.2f, 0.2f, 0.2f),
                newValue = Vector3f(0.4f, 0.5f, 0.6f),
            )
        )
        eventSystem.publish(
            EnvironmentAction.SetAmbientIntensityRequested(
                environment = lightingState,
                oldValue = 0.5f,
                newValue = 1.8f,
            )
        )

        verify(exactly = 2) { undoRedoManager.executeCommand(any()) }
        assertEquals(0.4f, lightingState.ambientColor.x, 0.0001f)
        assertEquals(0.5f, lightingState.ambientColor.y, 0.0001f)
        assertEquals(0.6f, lightingState.ambientColor.z, 0.0001f)
        assertEquals(1.8f, lightingState.ambientIntensity, 0.0001f)
    }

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
