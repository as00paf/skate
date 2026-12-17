package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.ecs.SceneCameraFixture
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.getAllComponents
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** The Skate game and Feature Showcase templates place their own cameras and are covered by their own tests. */
class NewSceneDefaultsTest {
    private val prefabs = mockk<PrefabsGenerator>(relaxed = true)

    @Test
    fun EmptyTemplate_SceneHasASunAndACameraThatSeesTheOrigin(@TempDir dir: File) {
        val scene = EmptyTemplate.buildScenes(TemplateContext(dir, "Game", NewProjectSettings(EmptyTemplate.ID)), prefabs).single()

        assertNotNull(SceneSun.of(scene))
        assertTrue(SceneCameraFixture.seesOrigin(scene))
    }

    @Test
    fun SampleTemplates_EverySceneHasACamera_TheLevelHasASun(@TempDir dir: File) {
        listOf(TetrisTemplate, MarbleRunTemplate).forEach { template ->
            val scenes = template.buildScenes(TemplateContext(dir, "Game", NewProjectSettings(template.id)), prefabs)
            // Later scenes may be 2D screens (a UI canvas): a camera, no sun needed.
            assertNotNull(SceneSun.of(scenes.first()), "${template.id}/${scenes.first().name} has no sun")
            scenes.forEach { scene ->
                assertTrue(scene.getAllComponents<CameraComponent>().isNotEmpty(), "${template.id}/${scene.name} has no camera")
            }
        }
    }
}
