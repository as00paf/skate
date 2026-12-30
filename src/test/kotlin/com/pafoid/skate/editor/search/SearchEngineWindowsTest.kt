package com.pafoid.skate.editor.search

import com.pafoid.skate.editor.search.data.SearchCategory
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.RecordingWindows
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.CameraComponent
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SearchEngineWindowsTest {
    private val log = mockk<LoggerService>(relaxed = true)
    private val strings = StringManager(log, "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
    private val scene = Scene("Main")
    private val engine = mockk<Engine>(relaxed = true) {
        every { logger } returns log
        every { stringManager } returns strings
        every { sceneManager } returns mockk<SceneManager>(relaxed = true) { every { currentScene } returns scene }
    }
    private val search = SearchEngine(engine, strings)
    private val windows = RecordingWindows().also { EditorViews.windows = it }

    @AfterEach
    fun tearDown() = EditorViews.reset()

    private fun openFirst(query: String): String {
        val first = runBlocking { search.search(query) }.values.first().first()
        assertTrue(search.navigate(first))
        return first.displayName
    }

    @Test
    fun Search_ListsTheQuestsWindowBeforeAnObjectOfThatName_AndOpensIt() {
        scene.addChild(GameObject("[Quests] Area"))
        assertTrue(SearchCategory.GAMEOBJECT in runBlocking { search.search("quests") }, "the object is found too")

        assertEquals("Quests", openFirst("quests"))
        strings.setLocale("fr")
        assertEquals("Quêtes", openFirst("quêtes"))
        assertEquals("Quêtes", openFirst("quests"))

        assertEquals(List(3) { "window.quests" }, windows.shown)
        assertEquals(emptyList<String>(), windows.calls, "an open window is shown, not toggled")
    }

    @Test
    fun Search_NamesTheObjectOfEachComponent() {
        listOf("Main Camera", "Map Camera").forEach { name ->
            scene.addChild(GameObject(name).apply { addComponent(CameraComponent()) })
        }
        val found = runBlocking { search.search("CameraComponent") }.getValue(SearchCategory.COMPONENT)
        assertEquals(setOf("Main Camera", "Map Camera"), found.map { it.subcategory }.toSet())
    }
}
