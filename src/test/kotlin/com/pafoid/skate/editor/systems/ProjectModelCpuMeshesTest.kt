package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.assets.cpumesh.CpuMeshSource
import com.pafoid.skate.engine.assets.cpumesh.ModelCpuMeshes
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
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** AST-63 / EDT-156: an open project reads models' CPU meshes (runtime fracture) from its files; closing it stops that. */
class ProjectModelCpuMeshesTest {
    // Not @TempDir: copied bundled assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir: File = kotlin.io.path.createTempDirectory("skate-cpumesh").toFile()

    @AfterEach
    fun cleanup() {
        ModelCpuMeshes.source = CpuMeshSource.NONE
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

    /** A closed unit cube, 12 triangles. */
    private fun cube(file: File): File = file.apply {
        parentFile.mkdirs()
        writeText(
            "v 0 0 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\nv 0 0 1\nv 1 0 1\nv 1 1 1\nv 0 1 1\n" +
                "f 1 4 3 2\nf 5 6 7 8\nf 1 2 6 5\nf 2 3 7 6\nf 4 8 7 3\nf 1 5 8 4\n",
        )
    }

    @Test
    fun openingAProject_ReadsModelMeshesFromItsFiles_ClosingStops() {
        val projects = ProjectManager(engine)
        assertTrue(projects.createProject("Quarry", dir, NewProjectSettings(template = "empty")).isSuccess)
        assertNotSame(CpuMeshSource.NONE, ModelCpuMeshes.source)

        val root = projects.currentProject!!.getProjectDirectory()
        val file = cube(File(root, "Assets/Models/Crate.obj"))
        val guid = projects.assetRegistry()!!.register(file).value
        val mesh = ModelCpuMeshes.get(guid)
        assertNotNull(mesh, ModelCpuMeshes.failure(guid))
        assertEquals(12, mesh!!.triangleCount)
        assertTrue(mesh.watertight)
        assertNotNull(ModelCpuMeshes.get("Assets/Models/Crate.obj"), "a project-relative path works too")

        projects.closeProject()
        assertSame(CpuMeshSource.NONE, ModelCpuMeshes.source)
        assertEquals(null, ModelCpuMeshes.get(guid), "no project, no meshes")
    }
}
