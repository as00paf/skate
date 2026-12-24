package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.project.SharedEngineDefaults
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetSettings
import com.pafoid.skate.engine.net.withMaxPlayers
import com.pafoid.skate.engine.net.withTickRate
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.SolverIterations
import com.pafoid.skate.engine.platform.PlatformSettings
import com.pafoid.skate.engine.platform.SteamAchievement
import com.pafoid.skate.engine.platform.SteamSettings
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class ProjectManagerCreateTest {
    // Not @TempDir: copied bundled assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir: File = kotlin.io.path.createTempDirectory("skate-create").toFile()

    @AfterEach
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
        Physics3DFactory.defaultBackend = PhysicsBackend.BULLET
    }

    @Test
    fun ProjectManager_CreateProject_OpensDefaultSceneSoHierarchyShowsIt() {
        val serializer = Serializer()
        val sceneManager = SceneManager(mockk(relaxed = true), EventSystem(), serializer, mockk(relaxed = true), mockk(relaxed = true))
        val engine = mockk<Engine>(relaxed = true)
        every { engine.eventSystem } returns EventSystem()
        every { engine.sceneManager } returns sceneManager
        every { engine.serializer } returns serializer
        every { engine.prefabsGenerator.spawnDefaultsSync() } answers { listOf(GameObject("Player")) }
        every { engine.prefabsGenerator.spawn(any(), any(), any()) } answers { GameObject("Prop") }
        every { engine.prefabsGenerator.referencesOnly() } returns engine.prefabsGenerator

        val result = ProjectManager(engine, engineAssetCopier = SharedEngineDefaults.copier()).createProject("P", dir)

        assertTrue(result.isSuccess, result.exceptionOrNull()?.toString())
        assertEquals("MainScene", sceneManager.currentScene?.name)
        assertEquals(listOf("Sun", "Player"), sceneManager.currentScene?.children?.map { it.name }?.take(2))
    }

    @Test
    fun ProjectManager_BuildProject_LeavesTheOpenProjectAlone_UntilOpened() {
        val serializer = Serializer()
        val sceneManager = SceneManager(mockk(relaxed = true), EventSystem(), serializer, mockk(relaxed = true), mockk(relaxed = true))
        val engine = mockk<Engine>(relaxed = true)
        every { engine.eventSystem } returns EventSystem()
        every { engine.sceneManager } returns sceneManager
        every { engine.serializer } returns serializer
        val projects = ProjectManager(engine, engineAssetCopier = SharedEngineDefaults.copier())
        assertTrue(projects.createProject("A", dir, NewProjectSettings(template = "empty", copyEngineDefaults = false)).isSuccess)
        val open = projects.currentProject
        val rootBefore = serializer.assetPaths.projectRoot
        val scenesBefore = sceneManager.openScenes.toList()

        val folder = projects.prepareProjectFolder("B", dir, NewProjectSettings(template = "empty", copyEngineDefaults = false)).getOrThrow()
        val prepared = projects.buildProject("B", dir, NewProjectSettings(template = "empty", copyEngineDefaults = false), folder).getOrThrow()

        assertSame(open, projects.currentProject)
        assertEquals(rootBefore, serializer.assetPaths.projectRoot)
        assertEquals(scenesBefore, sceneManager.openScenes.toList())
        assertTrue(File(dir, "B/B.skateproject").isFile, "the project file is written in the background")
        assertTrue(prepared.scenes.scenes.isNotEmpty() && prepared.scenes.failed.isEmpty(), prepared.scenes.failed.toString())
        assertEquals(File(dir, "B").absoluteFile, prepared.paths.projectRoot?.absoluteFile)

        assertTrue(projects.openCreatedProject(prepared).isSuccess)
        assertEquals("B", projects.currentProject?.name)
        assertEquals(File(dir, "B").absoluteFile, serializer.assetPaths.projectRoot?.absoluteFile)
        assertEquals(prepared.scenes.scenes.map { it.name }, sceneManager.openScenes.map { it.name })
    }

    @Test
    fun ProjectManager_OpenAndClose_ApplyTheProjectsPhysicsBackend() {
        val serializer = Serializer()
        val sceneManager = SceneManager(mockk(relaxed = true), EventSystem(), serializer, mockk(relaxed = true), mockk(relaxed = true))
        val engine = mockk<Engine>(relaxed = true)
        every { engine.eventSystem } returns EventSystem()
        every { engine.sceneManager } returns sceneManager
        every { engine.serializer } returns serializer
        val projects = ProjectManager(engine, engineAssetCopier = SharedEngineDefaults.copier())
        try {
            val settings = NewProjectSettings(template = "empty", physicsBackend = PhysicsBackend.SIMPLE, copyEngineDefaults = false)
            assertTrue(projects.createProject("Phys", dir, settings).isSuccess)
            assertEquals(PhysicsBackend.SIMPLE, Physics3DFactory.defaultBackend)

            projects.closeProject()
            assertEquals(PhysicsBackend.BULLET, Physics3DFactory.defaultBackend)

            assertTrue(projects.openProjectFile(File(dir, "Phys/Phys.skateproject")))
            assertEquals(PhysicsBackend.SIMPLE, Physics3DFactory.defaultBackend)
        } finally {
            Physics3DFactory.defaultBackend = PhysicsBackend.BULLET
        }
    }

    @Test
    fun ProjectManager_SaveOpenAndClose_KeepAndApplyTheSolverIterations() {
        val factory = Physics3DFactory
        val serializer = Serializer()
        val sceneManager = SceneManager(mockk(relaxed = true), EventSystem(), serializer, mockk(relaxed = true), mockk(relaxed = true))
        val engine = mockk<Engine>(relaxed = true)
        every { engine.eventSystem } returns EventSystem()
        every { engine.sceneManager } returns sceneManager
        every { engine.serializer } returns serializer
        val projects = ProjectManager(engine, engineAssetCopier = SharedEngineDefaults.copier())
        try {
            assertTrue(projects.createProject("Solver", dir, NewProjectSettings(template = "empty", copyEngineDefaults = false)).isSuccess)
            projects.currentProject.orFail().physicsSolverIterations = 35
            assertTrue(projects.saveProject())

            projects.closeProject()
            assertEquals(SolverIterations.DEFAULT, factory.solverIterations)

            assertTrue(projects.openProjectFile(File(dir, "Solver/Solver.skateproject")))
            assertEquals(35, projects.currentProject.orFail().physicsSolverIterations)
            assertEquals(35, factory.solverIterations)
        } finally {
            factory.solverIterations = SolverIterations.DEFAULT
        }
    }

    @Test
    fun ProjectManager_SaveOpenAndClose_KeepAndApplyTheNetworkAndSteamSettings() {
        val serializer = Serializer()
        val sceneManager = SceneManager(mockk(relaxed = true), EventSystem(), serializer, mockk(relaxed = true), mockk(relaxed = true))
        val engine = mockk<Engine>(relaxed = true)
        every { engine.eventSystem } returns EventSystem()
        every { engine.sceneManager } returns sceneManager
        every { engine.serializer } returns serializer
        val projects = ProjectManager(engine, engineAssetCopier = SharedEngineDefaults.copier())
        val network = NetConfig().withTickRate(30).withMaxPlayers(4)
        val steam = SteamSettings(enabled = true, appId = 480, achievements = listOf(SteamAchievement("FIRST_KICKFLIP")))
        try {
            assertTrue(projects.createProject("Net", dir, NewProjectSettings(template = "empty", copyEngineDefaults = false)).isSuccess)
            assertEquals(NetConfig(), NetSettings.config)
            projects.currentProject.orFail().network = network
            projects.currentProject.orFail().steam = steam
            assertTrue(projects.saveProject())

            projects.closeProject()
            assertEquals(NetConfig(), NetSettings.config)
            assertEquals(SteamSettings(), PlatformSettings.steam)

            assertTrue(projects.openProjectFile(File(dir, "Net/Net.skateproject")))
            assertEquals(network, projects.currentProject.orFail().network)
            assertEquals(network, NetSettings.config)
            assertEquals(steam, projects.currentProject.orFail().steam)
            assertEquals(steam, PlatformSettings.steam)
        } finally {
            NetSettings.config = NetConfig()
            PlatformSettings.steam = SteamSettings()
        }
    }

    @Test
    fun ProjectManager_SaveOpenAndClose_KeepAndApplyTheCollisionLayers() {
        val serializer = Serializer()
        val sceneManager = SceneManager(mockk(relaxed = true), EventSystem(), serializer, mockk(relaxed = true), mockk(relaxed = true))
        val engine = mockk<Engine>(relaxed = true)
        every { engine.eventSystem } returns EventSystem()
        every { engine.sceneManager } returns sceneManager
        every { engine.serializer } returns serializer
        val projects = ProjectManager(engine, engineAssetCopier = SharedEngineDefaults.copier())
        val table = CollisionLayerTable().withName(1, "Player").withPair(0, 1, false)
        try {
            assertTrue(projects.createProject("Layers", dir, NewProjectSettings(template = "empty", copyEngineDefaults = false)).isSuccess)
            projects.currentProject.orFail().collisionLayers = table
            assertTrue(projects.saveProject())

            projects.closeProject()
            assertEquals(CollisionLayerTable(), Physics3DFactory.collisionLayers)

            assertTrue(projects.openProjectFile(File(dir, "Layers/Layers.skateproject")))
            assertEquals(table, projects.currentProject.orFail().collisionLayers)
            assertEquals(table, Physics3DFactory.collisionLayers)
        } finally {
            Physics3DFactory.collisionLayers = CollisionLayerTable()
        }
    }

    @Test
    fun ProjectManager_CreateProject_OpensMainSceneExactlyOnce() {
        val serializer = Serializer()
        val sceneManager = spyk(SceneManager(mockk(relaxed = true), EventSystem(), serializer, mockk(relaxed = true), mockk(relaxed = true)))
        val engine = mockk<Engine>(relaxed = true)
        every { engine.eventSystem } returns EventSystem()
        every { engine.sceneManager } returns sceneManager
        every { engine.serializer } returns serializer

        assertTrue(ProjectManager(engine, engineAssetCopier = SharedEngineDefaults.copier()).createProject("P", dir, NewProjectSettings(copyEngineDefaults = false)).isSuccess)

        verify(exactly = 1) { sceneManager.openScenes(any()) }
        assertEquals(listOf("MainScene"), sceneManager.openScenes.map { it.name })
    }

    @Test
    fun ProjectManager_CreateProject_AppliesTheTemplateAndSettings() {
        val serializer = Serializer()
        val sceneManager = SceneManager(mockk(relaxed = true), EventSystem(), serializer, mockk(relaxed = true), mockk(relaxed = true))
        val engine = mockk<Engine>(relaxed = true)
        every { engine.eventSystem } returns EventSystem()
        every { engine.sceneManager } returns sceneManager
        every { engine.serializer } returns serializer
        val splash = File(dir, "my.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val settings = NewProjectSettings(
            template = "empty", targetFps = 90, physicsBackend = PhysicsBackend.SIMPLE,
            splashImage = splash, includeAiFiles = true, copyEngineDefaults = false,
        )

        val project = ProjectManager(engine, engineAssetCopier = SharedEngineDefaults.copier()).createProject("T", dir, settings).getOrThrow()

        assertEquals(90, project.targetFps)
        assertEquals(PhysicsBackend.SIMPLE, project.physicsBackend)
        assertTrue(project.splashPath.endsWith("splash.png"), project.splashPath)
        assertTrue(File(dir, "T/Assets/Textures/splash.png").isFile)
        assertTrue(File(dir, "T/AGENTS.md").isFile)
        assertEquals(listOf("MainScene"), sceneManager.openScenes.map { it.name })
        assertTrue(File(dir, "T/Assets/Models").isDirectory)
    }
}
