package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.terrain.TerrainSettingsSave
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** EDT-96: Save Scene also writes the inspector's terrain settings into the terrain assets, and reports their failure. */
class SaveSceneTerrainAssetsTest {
    private val scene = Scene("Main")
    private val project = mockk<Project> { every { getProjectDirectory() } returns File("proj") }
    private val projects = mockk<ProjectManager> { every { currentProject } returns project }
    private val scenes = mockk<SceneManager> { every { saveScene(any(), any()) } returns true }

    @Test
    fun SaveScene_SavesTheChangedTerrainAssetsOfTheScene() {
        val terrains = mockk<TerrainSettingsSave> { every { saveChanged(scene) } returns emptyList() }
        val command = SaveSceneCommand(scene, projects, scenes, terrains)
        command.execute()
        assertTrue(command.wasSuccessful())
        verify(exactly = 1) { terrains.saveChanged(scene) }
        verify(exactly = 1) { scenes.saveScene(scene, any()) }
    }

    @Test
    fun ATerrainAssetFailure_IsReported_ButTheSceneIsStillSaved() {
        val terrains = mockk<TerrainSettingsSave> { every { saveChanged(scene) } throws java.io.IOException("disk full") }
        val command = SaveSceneCommand(scene, projects, scenes, terrains)
        command.execute()
        assertFalse(command.wasSuccessful())
        assertEquals("Terrain asset: disk full", command.getFailureReason())
        verify(exactly = 1) { scenes.saveScene(scene, any()) }
    }
}
