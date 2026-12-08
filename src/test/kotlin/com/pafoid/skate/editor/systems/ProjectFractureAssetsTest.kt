package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.assets.fracture.FractureAssetSource
import com.pafoid.skate.engine.assets.fracture.FractureAssets
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.templates.NewProjectSettings
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** AST-61 / EDT-154: an open project reads `.skfracture` assets from its registry; closing it stops that. */
class ProjectFractureAssetsTest {
    // Not @TempDir: copied bundled assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir: File = kotlin.io.path.createTempDirectory("skate-fracture").toFile()

    @AfterEach
    fun cleanup() {
        FractureAssets.source = FractureAssetSource.NONE
        runCatching { dir.deleteRecursively() }
        Physics3DFactory.defaultBackend = PhysicsBackend.BULLET
    }

    private val serializer = Serializer()
    private val sceneManager = SceneManager(mockk(relaxed = true), EventSystem(), serializer, mockk(relaxed = true), mockk(relaxed = true))
    private val engine = mockk<Engine>(relaxed = true).also {
        every { it.eventSystem } returns EventSystem()
        every { it.sceneManager } returns sceneManager
        every { it.serializer } returns serializer
    }

    @Test
    fun openingAProject_ReadsFracturesFromItsFiles_ClosingStops() {
        val projects = ProjectManager(engine)
        assertTrue(projects.createProject("Quarry", dir, NewProjectSettings(template = "empty")).isSuccess)
        assertNotSame(FractureAssetSource.NONE, FractureAssets.source)

        val root = projects.currentProject!!.getProjectDirectory()
        val file = File(root, "Assets/Models/Rock.skfracture").apply { parentFile.mkdirs(); writeText("""{"version":1,"model":"rock","pieces":[]}""") }
        val guid = projects.assetRegistry()!!.register(file).value
        assertEquals("rock", FractureAssets.get(guid)?.model)

        projects.closeProject()
        assertSame(FractureAssetSource.NONE, FractureAssets.source)
    }
}
