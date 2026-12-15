package com.pafoid.skate.templates

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.ProjectStrings
import com.pafoid.skate.engine.ui.UITextComponent
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Opening a new Marble Run, Tetris or FPS arena project in the editor gives every HUD text key a value in the game strings. */
class TemplateHudStringsTest {
    private val dir: File = Files.createTempDirectory("skate-hud-strings").toFile()
    private val serializer = Serializer()
    private val logger = LoggerService()
    private val events = EventSystem()
    private val sceneManager = SceneManager(mockk<AssetsManager>(relaxed = true), events, serializer, SystemManager(), logger)
    /** The engine's game tables, loaded as the editor does at start. */
    private val gameStrings = StringManager(logger, logSource = "game").also { it.addStrings(Assets.Strings.GAME_STRINGS) }

    @AfterTest
    fun cleanUp() {
        runCatching { dir.deleteRecursively() }
    }

    private fun open(templateId: String): ProjectManager {
        val engine = mockk<Engine>(relaxed = true)
        every { engine.sceneManager } returns sceneManager
        every { engine.serializer } returns serializer
        every { engine.eventSystem } returns events
        every { engine.logger } returns logger
        every { engine.gameStrings } returns gameStrings
        every { engine.prefabsGenerator } returns PrefabsGenerator(engine)
        val manager = ProjectManager(engine)
        val created = manager.createProject("P_${templateId.replace('-', '_')}", dir, NewProjectSettings(templateId, copyEngineDefaults = false, versionControl = false))
        assertTrue(created.isSuccess, created.exceptionOrNull()?.stackTraceToString())
        return manager
    }

    private fun textKeys(root: GameObject): List<String> =
        listOfNotNull(root.getComponent<UITextComponent>()?.key?.takeIf { it.isNotEmpty() }) + root.children.flatMap(::textKeys)

    private fun assertHudTextShows(templateId: String, prefix: String) {
        val manager = open(templateId)
        val keys = sceneManager.openScenes.flatMap { scene -> scene.children.flatMap(::textKeys) }.distinct()
        val own = keys.filter { it.startsWith(prefix) }
        assertTrue(own.isNotEmpty(), "$templateId has HUD text")
        assertEquals(emptyList<String>(), keys.filterNot(gameStrings::hasString), "$templateId keys without text")

        manager.closeProject()
        assertTrue(own.none(gameStrings::hasString), "$templateId text is dropped on close")
        assertTrue(ProjectStrings.packInputs(File(dir, "P_${templateId.replace('-', '_')}")).isNotEmpty(), "$templateId ships its text")
    }

    @Test
    fun MarbleRun_HudTextShows() = assertHudTextShows(MarbleRunTemplate.ID, "marble.")

    @Test
    fun Tetris_HudTextShows() = assertHudTextShows(TetrisTemplate.ID, "tetris.")

    @Test
    fun FpsArena_HudTextShows() = assertHudTextShows(FpsArenaTemplate.ID, "fps.")
}
