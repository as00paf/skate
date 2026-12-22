package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.data.EditorInputMappings
import com.pafoid.skate.editor.data.EditorInputState
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.settings.EditorSettings
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.input.InputProvider
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EditorInputHandlerEventRoutingTest {
    private val events = EventSystem()
    private val undo = UndoRedoManager(events, mockk(relaxed = true))
    private val scene = Scene("Main")
    private val mappings = EditorInputMappings()
    private val input = mockk<InputProvider>(relaxed = true)

    private val handler: EditorInputHandler = run {
        val sceneManager = mockk<SceneManager>(relaxed = true) { every { currentScene } returns scene }
        val engine = mockk<Engine>(relaxed = true) {
            every { eventSystem } returns events
            every { inputProvider } returns input
            every { this@mockk.sceneManager } returns sceneManager
            every { gameObjectManager } returns GameObjectManager().also { it.init(scene) }
        }
        val settingsManager = mockk<EditorSettingsManager> {
            every { editorSettings } returns EditorSettings(editorInputMappings = mappings)
        }
        every { input.isControlKeyDown() } returns false
        every { input.keyBeginPress(any()) } answers { firstArg<Int>() == mappings.hierarchyCreateNew.keyboardKey }
        EditorViews.engine = engine
        EditorViews.session = EditorSession(engine, mockk(relaxed = true), undo)
        EditorInputHandler(EditorInputState(), engine, settingsManager)
    }

    @AfterEach
    fun tearDown() = EditorViews.reset()

    @Test
    fun `insert runs create empty through the session`() {
        handler.update()

        assertEquals(1, scene.children.size, "one object created")
        assertEquals(1, undo.getUndoCount(), "one Undo entry")
    }
}
