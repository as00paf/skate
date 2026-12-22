package com.pafoid.skate.editor.search.providers

import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.ObjectControls
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

class ActionSearchProviderDuplicateFlowTest {
    @AfterEach
    fun tearDown() = EditorViews.reset()

    @Test
    fun `duplicate action duplicates the selected object`() = runBlocking {
        val eventSystem = EventSystem()
        val sceneManager = mockk<SceneManager>(relaxed = true)
        val logger = mockk<LoggerService>(relaxed = true)
        val selected = GameObject("Selected")
        val scene = mockk<Scene>(relaxed = true)

        every { scene.selectedGameObject } returns selected
        every { sceneManager.currentScene } returns scene

        var received: GameObject? = null
        EditorViews.objects = object : ObjectControls {
            override fun duplicate(gameObject: GameObject) {
                received = gameObject
            }
        }

        val engine = mockk<Engine>()
        every { engine.sceneManager } returns sceneManager
        every { engine.logger } returns logger
        every { engine.eventSystem } returns eventSystem
        every { engine.stringManager } returns StringManager(logger, "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
        EditorViews.engine = engine
        val provider = ActionSearchProvider(engine)
        val duplicateResult = provider.search("duplicate")
            .firstOrNull { it.metadata["actionId"] == "edit.duplicate" }

        assertNotNull(duplicateResult)

        val result = duplicateResult ?: return@runBlocking
        provider.navigate(result)

        assertEquals(selected, received)
    }
}
