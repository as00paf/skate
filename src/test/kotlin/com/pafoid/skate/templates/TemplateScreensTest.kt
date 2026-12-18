package com.pafoid.skate.templates

import com.pafoid.skate.editor.vcs.VcsAuthor
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ui.UiKind
import com.pafoid.skate.templates.showcase.FeatureShowcase
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** The engine adds no game screen: each template's scenes, read back from the new project, ship the ones it uses. */
class TemplateScreensTest {

    private val dir: File = Files.createTempDirectory("skate-screens").toFile()
    private val prefabs = prefabsOver(pathEchoAssets())
    private val screens = listOf(UiKind.PAUSE_MENU, UiKind.INVENTORY_SCREEN, UiKind.CONTAINER_SCREEN)

    @AfterTest
    fun cleanUp() {
        runCatching { dir.deleteRecursively() }
    }

    private fun scenesOf(templateId: String): List<Scene> {
        val name = "P_${templateId.replace('-', '_')}"
        val settings = NewProjectSettings(templateId, copyEngineDefaults = false, versionControl = false)
        ProjectCreator(Serializer(), author = { VcsAuthor("Test", "test@example.com") })
            .create(name, dir, settings, prefabs).getOrThrow()
        val projectDir = File(dir, name)
        val serializer = Serializer(AssetPaths().apply { projectRoot = projectDir })
        return TemplateRegistry.require(templateId).sceneNames.map { scene ->
            val text = File(projectDir, "Scenes/$scene.scene").readText()
            assertNotNull(serializer.decodeFile<Scene?>(FileKind.SCENE, text), "$templateId/$scene")
        }
    }

    private fun held(scene: Scene) = screens.filter { TemplateScreens.holds(scene, it) }.toSet()

    private fun expected(templateId: String): Set<UiKind> = when (templateId) {
        SkateGameTemplate.ID -> setOf(UiKind.PAUSE_MENU, UiKind.INVENTORY_SCREEN)
        FeatureShowcaseTemplate.ID -> FeatureShowcase.SCREENS
        else -> setOf(UiKind.PAUSE_MENU)
    }

    @Test
    fun everyTemplateScene_HoldsExactlyTheScreensItsGameUses() {
        TemplateRegistry.ids().forEach { id ->
            scenesOf(id).forEach { scene ->
                assertEquals(expected(id), held(scene), "$id/${scene.name}")
            }
        }
    }

    @Test
    fun addTo_AddsOnlyWhatTheSceneLacks() {
        val scene = Scene("Level")
        TemplateScreens.addTo(scene, setOf(UiKind.PAUSE_MENU))
        TemplateScreens.addTo(scene, setOf(UiKind.PAUSE_MENU, UiKind.CONTAINER_SCREEN))
        assertEquals(2, scene.children.size)
        assertEquals(setOf(UiKind.PAUSE_MENU, UiKind.CONTAINER_SCREEN), held(scene))
    }
}
