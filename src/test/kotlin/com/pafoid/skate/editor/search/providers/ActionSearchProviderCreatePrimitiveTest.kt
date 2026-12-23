package com.pafoid.skate.editor.search.providers

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorActions
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.text.WorldTextComponent
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ActionSearchProviderCreatePrimitiveTest {
    private val events = EventSystem()
    private val log = mockk<LoggerService>(relaxed = true)
    private val scene = Scene("Main")
    private val undo = UndoRedoManager(events, log)
    private val engine = mockk<Engine>(relaxed = true) {
        every { logger } returns log
        every { eventSystem } returns events
        every { sceneManager } returns mockk<SceneManager>(relaxed = true) { every { currentScene } returns scene }
        every { gameObjectManager } returns GameObjectManager().also { it.init(scene) }
        every { stringManager } returns StringManager(log, "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
    }

    @AfterEach
    fun tearDown() = EditorViews.reset()

    @Test
    fun ThePalette_ListsTheRegistry() = runBlocking {
        val provider = ActionSearchProvider(engine)
        val found = provider.search("fetch").map { it.metadata["actionId"] }
        assertTrue(EditorActions.VCS_FETCH in found, "$found")
        val all = provider.search("e").map { it.metadata["actionId"] }.toSet()
        assertTrue(all.all { id -> EditorActions.searchable.any { it.id == id } }, "only registry actions: $all")
    }

    @Test
    fun CreatePrimitive_CreatesAUnitCube_WithOneUndoEntry() = runBlocking {
        EditorViews.engine = engine
        EditorViews.session = EditorSession(engine, mockk(relaxed = true), undo)
        val provider = ActionSearchProvider(engine)

        provider.navigate(provider.search("primitive").first { it.metadata["actionId"] == "create.3d.cube" })

        assertEquals(listOf("Cube"), scene.children.map { it.name })
        assertEquals(1, undo.getUndoCount())
    }

    @Test
    fun Create3dText_CreatesALabelInOneUndoStep_InTheEditorsLanguage() {
        EditorViews.engine = engine
        EditorViews.session = EditorSession(engine, mockk(relaxed = true), undo)

        EditorActions.run(EditorActions.CREATE_3D_TEXT)
        engine.stringManager.setLocale("fr")
        EditorActions.run(EditorActions.CREATE_3D_TEXT)

        val texts = scene.children.map { it.getComponent<WorldTextComponent>()?.text }
        assertEquals(listOf("Text", "Texte"), texts)
        assertEquals(scene.children.last(), scene.selectedGameObject)
        assertEquals("entity.create", EditorActions.operationOf(EditorActions.CREATE_3D_TEXT))
        assertEquals(2, undo.getUndoCount())
        undo.undo()
        undo.undo()
        assertTrue(scene.children.isEmpty())
    }
}
