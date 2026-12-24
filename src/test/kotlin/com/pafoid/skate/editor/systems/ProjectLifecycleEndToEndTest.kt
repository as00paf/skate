package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.commands.project.LoadLastProjectCommand
import com.pafoid.skate.editor.commands.project.OpenProjectFileCommand
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.project.ExportWizard
import com.pafoid.skate.editor.project.ProjectLifecycle
import com.pafoid.skate.editor.project.SharedEngineDefaults
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.pack.ByteArrayPackSource
import com.pafoid.skate.engine.assets.pack.PackBuilder
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.JobSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.Window
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.AudioSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.ParticleSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.launcher.GameBin
import com.pafoid.skate.engine.launcher.GameGraphics
import com.pafoid.skate.engine.launcher.loadProjectAndIcon
import com.pafoid.skate.engine.launcher.readFileHeader
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.vulkan.FrameDiff
import com.pafoid.skate.engine.render.rhi.vulkan.RhiBackend
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.engine.utils.ProjectExporter
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.createWithShowcase
import com.pafoid.skate.templates.showcase.FeatureShowcase
import com.pafoid.skate.templates.showcase.descendants
import com.pafoid.skate.testing.GpuTest
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.MethodOrderer
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.TestMethodOrder
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import java.nio.ByteBuffer

/** [AssetsManager] is reference-only, as headless: no GL, and a reference to a missing file fails here. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation::class)
class ProjectLifecycleEndToEndTest {

    // Not @TempDir: copied bundled assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir: File = kotlin.io.path.createTempDirectory("skate-lifecycle").toFile()
    private val userData = File(dir, "UserData").also { it.mkdirs() }
    private val settingsFile = File(userData, "editor.settings")
    private val workspace = File(dir, "Workspace").also { it.mkdirs() }

    private val logger = LoggerService().also { it.consoleSink = { _, _ -> } }
    private val serializer = Serializer()
    private val events = EventSystem(logger)
    private val jobs = JobSystem(logger = logger)
    private val systems = SystemManager()
    private val assets = headlessAssets(serializer, logger)
    private val sceneManager = SceneManager(assets, events, serializer, systems, logger)
    private val al = FakeAudioBackend()
    private val debug = mockk<DebugRenderer>(relaxed = true)
    private lateinit var world: BulletPhysics3D

    private val engine = mockk<Engine>(relaxed = true).also {
        every { it.assetsManager } returns assets
        every { it.sceneManager } returns sceneManager
        every { it.serializer } returns serializer
        every { it.eventSystem } returns events
        every { it.logger } returns logger
        every { it.systemManager } returns systems
        every { it.jobSystem } returns jobs
    }
    private val projects = ProjectManager(engine, engineAssetCopier = SharedEngineDefaults.copier())
    private val settings = EditorSettingsManager(serializer, events, logger, mockk(relaxed = true), settingsFile)
    private val wizard = ExportWizard()

    private val projectName = "Lifecycle"
    private lateinit var projectFile: File
    private lateinit var exportDir: File
    private lateinit var vkProjectFile: File
    private lateinit var vkExportDir: File
    private lateinit var gameSkater: GameObject
    private var gameErrors: List<String> = emptyList()

    @BeforeAll
    fun startEditor() {
        NativeLibraryLoader().loadNativeLibrary()
        world = BulletPhysics3D(debug)
        every { engine.prefabsGenerator } returns PrefabsGenerator(engine)
        val physics = PhysicsSystem(debug, events, physics3d = world)
        val cameras = CameraManager(events)
        listOf(
            GameObjectManager(), TransformSystem(), cameras,
            AudioSystem(AudioEngine(logger, al.backend), logger, assets, cameras),
            physics, PhysicsFrameSystem(physics), AnimationSystem(), ParticleSystem(),
        ).forEach { systems.addSystem(it) }
        systems.start()
        settings.loadSettings() // first launch: creates the settings file
        mockk<com.pafoid.skate.editor.systems.UndoRedoManager>(relaxed = true).let { undo ->
            val session = com.pafoid.skate.editor.operations.EditorSession(engine, projects, undo)
            ProjectLifecycle(engine, projects, settings, mockk(relaxed = true), session = session).also { it.start() }
        }
        events.subscribe<ProjectEvent.ExportProgressed> { wizard.onProgress(it.progress) }
        events.subscribe<ProjectEvent.ExportFinished> { wizard.onFinished(it.result) }
        logger.clearLogs()
    }

    @AfterAll
    fun cleanup() {
        EditorViews.reset()
        runCatching { systems.destroy() }
        runCatching { world.destroy() }
        runCatching { jobs.destroy() }
        runCatching { dir.deleteRecursively() }
    }

    private fun assertNoErrors(step: String) {
        val errors = errorsIn(logger)
        assertEquals(emptyList<String>(), errors, "ERROR logs during '$step'")
        assertEquals(emptyList<String>(), assets.missingReferences.filterNot(::isKnownIssue), "unresolved asset references during '$step'")
        assertTrue(assets.get3dModels().all { it.mesh.isEmpty() } && assets.getTextures().all { it.rhi == null }, "GPU upload during '$step'")
        logger.clearLogs()
        assets.clearMissingReferences()
    }

    private fun restartedSettings() =
        EditorSettingsManager(Serializer(), EventSystem(), logger, mockk(relaxed = true), settingsFile).also { it.loadSettings() }

    private fun scene(name: String) = sceneManager.openScenes.single { it.name == name }

    private fun assertProjectOpen(file: File, step: String) {
        val project = projects.currentProject
        assertNotNull(project, "no project open after $step")
        assertEquals(file.absolutePath, project.orFail().projectPath, step)
        assertEquals(listOf("MainScene", FeatureShowcase.SCENE_NAME), sceneManager.openScenes.map { it.name }, step)
        assertEquals("MainScene", sceneManager.currentScene?.name, step)
        assertTrue(File(project.defaultScene).isFile, "$step: default scene ${project.defaultScene}")
        project.scenesPath.forEach { assertTrue(File(it).isFile, "$step: scene $it") }
        assertEquals(EDITED_PHYSICS_FPS, project.physicsFPS, "$step: project settings")
        assertEquals(EDITED_DESCRIPTION, project.description, "$step: project settings")
        assertNotNull(scene("MainScene").children.singleOrNull { it.name == ADDED_OBJECT }, "$step: saved scene edit")
        assertReferencesResolve(step)
    }

    private fun assertReferencesResolve(step: String) {
        val all = sceneManager.openScenes.flatMap { it.descendants() }
        val controlled = all.filter { it.getComponent<Animator>()?.controllerPath != null }
        assertTrue(controlled.isNotEmpty(), "$step: no animator with a controller")
        controlled.forEach {
            assertNotNull(it.requireComponent<Animator>().stateMachine, "$step: ${it.name} controller not loaded")
        }
        val materials = all.mapNotNull { it.getComponent<RenderComponent>() }.filter { it.materialPath != null }
        assertTrue(materials.isNotEmpty(), "$step: no .skmat material in the default project")
        materials.forEach {
            assertNull(it.resolveMaterialAsset(assets::readText) { p -> Texture(filePath = p) }, "$step: ${it.materialPath}")
        }
        val sounds = all.mapNotNull { it.getComponent<AudioComponent>()?.soundFilePath }
        assertTrue(sounds.isNotEmpty(), "$step: no sound in the default project")
        sounds.forEach { assertTrue(File(assets.paths.localPath(it)).isFile, "$step: sound $it") }
    }

    private fun createWithShowcase(name: String, settings: NewProjectSettings) =
        projects.createWithShowcase(engine, serializer, name, workspace, settings)

    @Test
    @Order(1)
    fun Lifecycle_1_CreateEditAndSaveANewProject() {
        val created = createWithShowcase(projectName, NewProjectSettings())
        assertTrue(created.isSuccess, created.exceptionOrNull()?.toString())
        projectFile = File(workspace, "$projectName/$projectName.skateproject").absoluteFile
        assertTrue(projectFile.isFile)

        val project = projects.currentProject.orFail()
        project.physicsFPS = EDITED_PHYSICS_FPS
        project.description = EDITED_DESCRIPTION
        val main = scene("MainScene")
        main.addChild(GameObject(ADDED_OBJECT).also { it.addComponent(Transform(Vector3f(1f, 2f, 3f))) })
        assertTrue(sceneManager.saveScene(main, File(project.defaultScene).parent))
        assertTrue(projects.saveProject())

        assertEquals(projectFile.absolutePath, settings.recentProjects.first().projectPath)
        assertProjectOpen(projectFile, "create")
        assertNoErrors("create")
    }

    @Test
    @Order(2)
    fun Lifecycle_2_CloseThenReopenFromRecentProjects() {
        projects.closeProject()
        assertFalse(projects.hasProject())
        assertTrue(sceneManager.openScenes.isEmpty())

        val recent = restartedSettings().recentProjects
        assertEquals(projectFile.absolutePath, recent.first().projectPath)
        val open = OpenProjectFileCommand(projects, File(recent.first().projectPath))
        open.execute()
        assertTrue(open.wasSuccessful(), "Recent Projects could not open ${recent.first().projectPath}")
        assertProjectOpen(projectFile, "reopen from Recent Projects")
        assertNoErrors("reopen from Recent Projects")
    }

    @Test
    @Order(3)
    fun Lifecycle_3_CloseThenReopenAtStartupAsLastProject() {
        projects.closeProject()
        val load = LoadLastProjectCommand(projects, restartedSettings())
        load.execute()
        assertTrue(load.wasSuccessful(), "startup could not reopen the last project")
        assertProjectOpen(projectFile, "startup last project")
        assertNoErrors("startup last project")
    }

    @Test
    @Order(4)
    fun Lifecycle_4_MoveTheProjectFolderAndOpenIt() {
        projects.closeProject()
        val moved = File(dir, "Moved").also { it.mkdirs() }
        assertTrue(File(workspace, projectName).renameTo(File(moved, projectName)), "a move, as the user does in Explorer")
        assertFalse(projectFile.exists())
        assertTrue(restartedSettings().recentProjects.isEmpty(), "the old location is gone")

        projectFile = File(moved, "$projectName/$projectName.skateproject").absoluteFile
        assertTrue(projects.openProjectFile(projectFile))
        assertProjectOpen(projectFile, "open moved project")
        val root = projectFile.parentFile.absolutePath
        assertTrue(
            projects.currentProject.orFail().defaultScene.startsWith(root),
            projects.currentProject.orFail().defaultScene,
        )
        val audio = scene(FeatureShowcase.SCENE_NAME).descendants().firstNotNullOf { it.getComponent<AudioComponent>() }
        assertTrue(assets.paths.localPath(audio.soundFilePath).startsWith(root))
        assertEquals(projectFile.absolutePath, restartedSettings().recentProjects.first().projectPath)
        assertNoErrors("open moved project")
    }

    @Test
    @Order(5)
    fun Lifecycle_5_SwitchToTheShowcasePlayThenStop() = playShowcaseThenStop("Play/Stop")

    private fun playShowcaseThenStop(step: String) {
        val showcase = scene(FeatureShowcase.SCENE_NAME)
        sceneManager.switchScene(showcase)
        assertEquals(FeatureShowcase.SCENE_NAME, sceneManager.currentScene?.name)

        val snapshot = ScenePlaySnapshot.capture(showcase, serializer)
        val box = showcase.findFirstByName("[Physics] Box_4").orFail()
        val startY = box.requireComponent<Transform>().translation.y
        val character = showcase.findFirstByName("[Animation] Character").orFail().requireComponent<Animator>()
        repeat(120) {
            systems.update(DT)
            showcase.isRunning = true
        }
        assertNotNull(box.requireComponent<RigidBody3D>().rawBody, "physics body not created in Play")
        assertTrue(box.requireComponent<Transform>().translation.y < startY - 0.05f, "physics did not run in Play")
        assertTrue(character.currentTime > 1.9f, "animation did not run in Play: ${character.currentTime}")
        assertTrue(al.playing.isNotEmpty(), "no audio source playing in Play (AUD-09)")

        val restored = snapshot.restore(sceneManager, serializer, showcase)
        restored.isRunning = false
        systems.update(DT)
        assertEquals(restored, sceneManager.currentScene)
        val restoredBox = restored.findFirstByName("[Physics] Box_4").orFail()
        assertEquals(startY, restoredBox.requireComponent<Transform>().translation.y, 1e-4f)
        assertTrue(al.playing.isEmpty(), "audio still playing after Stop: ${al.playing.size}")
        sceneManager.switchScene(scene("MainScene"))
        assertNoErrors(step)
    }

    @Test
    @Order(6)
    fun Lifecycle_6_ExportThroughTheWizard() {
        exportDir = exportWithWizard(File(dir, "Export"))
        assertNoErrors("export")
    }

    private fun exportWithWizard(output: File): File {
        val project = projects.currentProject.orFail()
        wizard.load(project, ProjectExporter(logger).sceneFiles(project, wizard.options(project)))
        assertEquals(2, wizard.includedSceneCount)
        wizard.target = ExportTarget.PACK_ONLY
        wizard.outputDir = output.path
        assertTrue(wizard.canStart(project, gameJar = null), "wizard issues: ${wizard.issues(project, null)}")
        wizard.start()
        try {
            EditorViews.project.export(wizard.options(project))
            awaitExport()
            assertEquals(ExportWizard.Phase.SUCCEEDED, wizard.phase, "export failed: ${wizard.result}")
            assertTrue(File(output, "game.bin").isFile)
        } finally {
            // A failed export must not leave the wizard busy: the next export (step 9) could not start.
            wizard.reset()
        }
        return output
    }

    /**
     * Pumps the main-thread queue until the export ends. No total deadline: the jacoco agent makes the export 3-4x
     * slower (PACK_ONLY export: ~14 s plain, 45-60+ s on the nightly coverage job). The wait fails only when the
     * export reports no progress for [EXPORT_STALL_MS], i.e. it is hung, not slow.
     */
    private fun awaitExport() {
        val started = System.nanoTime()
        var lastProgress = wizard.progress
        var lastChange = started
        var longestGap = 0L
        while (wizard.phase != ExportWizard.Phase.SUCCEEDED && wizard.phase != ExportWizard.Phase.FAILED) {
            val now = System.nanoTime()
            if (wizard.progress != lastProgress) {
                longestGap = maxOf(longestGap, now - lastChange)
                lastProgress = wizard.progress
                lastChange = now
            }
            val stalled = (now - lastChange) / 1_000_000
            assertTrue(stalled < EXPORT_STALL_MS) {
                "export stalled ${stalled / 1000} s at ${wizard.phase} ${wizard.progress}"
            }
            jobs.update()
            Thread.sleep(10)
        }
        val ms = { nanos: Long -> nanos / 1_000_000 }
        println("QA-71: export took ${ms(System.nanoTime() - started)} ms, longest progress gap ${ms(longestGap)} ms")
    }

    @Test
    @Order(7)
    fun Lifecycle_7_ExportedGameOpensHeadlessFromThePackAlone() {
        projects.closeProject()
        val projectDir = projectFile.parentFile
        val hidden = File(dir, "Hidden")
        assertTrue(projectDir.renameTo(hidden), "could not move the project away")

        val launchedFrom = File(dir, "Elsewhere").also { it.mkdirs() }
        val exportedJar = File(exportDir, "skate-game.jar").also { it.writeText("stand-in: the PACK_ONLY export has no jar") }
        val bin = (GameBin.read(LoggerService(), GameBin.candidates(null, exportedJar, launchedFrom)) ?: fail("game.bin not found next to the jar")).bytes
        val (atlas, headerSize) = readFileHeader(ByteArrayPackSource(bin))
        assertNotNull(atlas, "game.bin header unreadable")
        val (packed, _) = loadProjectAndIcon(ByteArrayPackSource(bin), atlas.orFail(), headerSize)
        assertNotNull(packed, "no project file in game.bin")
        assertExportedSettings(packed.orFail())

        val gameLogger = LoggerService().also { it.consoleSink = { _, _ -> } }
        val gameSerializer = Serializer()
        val gameAssets = headlessAssets(gameSerializer, gameLogger)
        val gameEvents = EventSystem(gameLogger)
        val gameScenes = SceneManager(gameAssets, gameEvents, gameSerializer, SystemManager(), gameLogger)
        val game = mockk<Engine>(relaxed = true).also {
            every { it.assetsManager } returns gameAssets
            every { it.sceneManager } returns gameScenes
            every { it.serializer } returns gameSerializer
            every { it.eventSystem } returns gameEvents
            every { it.logger } returns gameLogger
        }
        assertTrue(ProjectManager(game).openProject(packed, bin, atlas, headerSize), "the exported game could not open its project")
        val main = gameScenes.currentScene
        assertEquals("MainScene", main?.name)
        assertNotNull(
            main.orFail().children.singleOrNull { it.name == ADDED_OBJECT },
            "saved scene edit missing from the export",
        )
        gameSkater = main.children.flatMap { listOf(it) + it.children }.first { it.getComponent<Animator>()?.controllerPath != null }

        val showcasePath = packed.scenesPath.single { it.endsWith("${FeatureShowcase.SCENE_NAME}.scene") }
        val showcase = gameSerializer.decodeFile<Scene>(FileKind.SCENE, gameAssets.readText(showcasePath).orFail())
        gameScenes.resolveSceneReferences(showcase)
        val all = showcase.descendants()
        all.mapNotNull { it.getComponent<RenderComponent>() }.filter { it.materialPath != null }.forEach {
            assertNull(it.resolveMaterialAsset(gameAssets::readText) { p -> Texture(filePath = p) }, "packed ${it.materialPath}")
        }
        all.mapNotNull { it.getComponent<AudioComponent>()?.soundFilePath }.forEach {
            assertTrue(File(gameAssets.paths.localPath(it)).isFile, "packed sound $it")
        }
        gameErrors = errorsIn(gameLogger)
        assertEquals(emptyList<String>(), gameAssets.missingReferences.filterNot(::isKnownIssue), "references missing from game.bin")
        hidden.renameTo(projectDir)
    }

    @Test
    @Order(8)
    fun Lifecycle_8_ExportedSkaterKeepsItsClipsAndControllerWithoutErrors() {
        val animator = gameSkater.requireComponent<Animator>()
        assertTrue(animator.animations.isNotEmpty(), "${gameSkater.name} lost its clips in the exported game")
        assertNotNull(animator.stateMachine, "${gameSkater.name} controller not loaded from the pack")
        assertEquals(emptyList<String>(), gameErrors, "ERROR logs in the exported game")
    }

    @Test
    @Order(9)
    fun Lifecycle_9_VulkanProjectSavesReopensAndExportsWithItsBackend() {
        val created = createWithShowcase(VK_PROJECT, NewProjectSettings(graphicsBackend = GraphicsBackend.VULKAN, copyEngineDefaults = false))
        assertTrue(created.isSuccess, created.exceptionOrNull()?.toString())
        vkProjectFile = File(workspace, "$VK_PROJECT/$VK_PROJECT.skateproject").absoluteFile
        val vkAssets = File(vkProjectFile.parentFile, "Assets")
        assertFalse(File(vkAssets, "Models/james.glb").exists(), "reference mode copies no models")
        assertTrue(File(vkAssets, "Shaders/shader_3d_default.glsl").isFile, "basic shaders are always copied")
        assertTrue(projects.saveProject())
        projects.closeProject()
        val recent = restartedSettings().recentProjects.first()
        assertEquals(vkProjectFile.absolutePath, recent.projectPath)
        assertTrue(projects.openProjectFile(File(recent.projectPath)))
        assertEquals(GraphicsBackend.VULKAN, projects.currentProject.orFail().graphicsBackend, "backend lost on reopen")
        assertReferencesResolve("open Vulkan project")
        playShowcaseThenStop("Play/Stop, engine defaults not copied")

        vkExportDir = exportWithWizard(File(dir, "ExportVulkan"))
        val bin = File(vkExportDir, "game.bin").readBytes()
        val (atlas, headerSize) = readFileHeader(ByteArrayPackSource(bin))
        val (packed, _) = loadProjectAndIcon(ByteArrayPackSource(bin), atlas.orFail(), headerSize)
        assertEquals(GraphicsBackend.VULKAN, packed.orFail().graphicsBackend, "packed project")
        val entries = atlas.values.flatten().associateBy { it.path }
        fun packedText(path: String) = entries.getValue(path).let { PackBuilder.extract(bin, it.position + headerSize, it.size, it.compressed) }.toString(Charsets.UTF_8)
        val sceneRefs = packed.scenesPath.flatMap { path -> Regex("\"(engine:[^\"]+)\"").findAll(packedText(path)).map { it.groupValues[1] }.toList() }.toSet()
        val packedPaths = entries.keys
        assertTrue(EngineDefaults.Models.JAMES in sceneRefs, "scenes reference engine defaults: $sceneRefs")
        assertEquals(emptyList<String>(), (sceneRefs - packedPaths).filterNot(EngineDefaults::isBuiltIn).sorted(), "engine defaults missing from the reference-mode pack")
        val store = GameSettingsStore(gameSettingsFileIn(vkExportDir), logger)
        assertEquals(GraphicsBackend.VULKAN, store.settings.graphicsBackend, "game.settings.json")
        // GameMain's choice: no -D override, the player's settings file, then the packed project.
        assertEquals(GraphicsBackend.VULKAN, GameGraphics.requested(packed.graphicsBackend, store, property = null))
        projects.closeProject()
        assertNoErrors("Vulkan project export")
    }

    @Test
    @Order(10)
    @GpuTest
    fun Lifecycle_10_VulkanExportStartsOnVulkanOrFallsBackWithTheDocumentedLog() {
        assumeTrue(RhiBackend.selected() == RhiBackend.VULKAN, "Vulkan is opt-in: set SKATE_RHI=vulkan")
        assumeTrue(glfwInit(), "no GLFW")
        // TestGpu runs the gpu-tagged steps alone: build the Vulkan export here when step 9 ran elsewhere
        if (!::vkExportDir.isInitialized) Lifecycle_9_VulkanProjectSavesReopensAndExportsWithItsBackend()
        val validationErrors = VulkanDevice.validationErrors
        val bin = File(vkExportDir, "game.bin").readBytes()
        val (atlas, headerSize) = readFileHeader(ByteArrayPackSource(bin))
        val (packed, _) = loadProjectAndIcon(ByteArrayPackSource(bin), atlas.orFail(), headerSize)
        val store = GameSettingsStore(gameSettingsFileIn(vkExportDir), logger)

        val engine = Engine()
        engine.logger.consoleSink = { _, _ -> }
        val requested = GameGraphics.requested(packed.orFail().graphicsBackend, store, property = null)
        val started = GameGraphics.start(requested, engine.logger, store) { backend ->
            Window(1280, 720, packed.name, backend = backend)
        }
        val window = started.window
        val startLog = engine.logger.logs.map { it.message }
        if (started.fellBack) {
            assertTrue(window.device !is VulkanDevice)
            assertTrue(startLog.any { it.startsWith("Graphics backend VULKAN could not start") && it.endsWith("falling back to OPENGL.") }, "fallback log: $startLog")
            assertTrue(store.settings.graphicsNote?.contains("The game ran on OPENGL") == true, "fallback note in game.settings.json")
        } else {
            assertEquals(GraphicsBackend.VULKAN, started.backend)
            assertTrue(window.device is VulkanDevice, "the game runs on ${window.device::class.simpleName}")
            assertTrue(startLog.any { it.startsWith("Graphics backend: VULKAN") }, "start log: $startLog")
        }
        println("QA-16: exported game requested ${started.requested}, runs on ${started.backend} (${window.device::class.simpleName})")
        engine.logger.clearLogs()
        try {
            engine.start(window.glfwWindow, window.device)
            assertTrue(ProjectManager(engine, engineAssetCopier = SharedEngineDefaults.copier()).openProject(packed, bin, atlas, headerSize), "the exported game could not open its project")
            assertEquals("MainScene", engine.sceneManager.currentScene?.name)
            engine.runtimePlaying = true
            val disabled = engine.renderer.renderGraph.getAllPasses().filter { !it.isEnabled }.map { it.name }
            repeat(120) {
                engine.update(1f / 60f)
                window.device.commandList().blit(engine.renderer.frameBuffer.target, null, dstRect = IntRect(0, 0, window.width, window.height), filter = Filter.LINEAR)
                window.device.endFrame()
            }
            val pixels = ByteBuffer.allocateDirect(GAME_W * GAME_H * 4)
            window.device.readPixels(engine.renderer.frameBuffer.target, 0, IntRect(0, 0, GAME_W, GAME_H), PixelFormat.RGBA8, pixels)
            val frame = ByteArray(pixels.capacity()).also { pixels.get(it) }
            assertTrue(FrameDiff.distinctColours(frame) > 20, "the game frame is flat (${FrameDiff.distinctColours(frame)} colours)")
            val skater = engine.sceneManager.currentScene.orFail().children.flatMap { listOf(it) + it.children }
                .first { it.getComponent<Animator>()?.controllerPath != null }.requireComponent<Animator>()
            assertNotNull(skater.stateMachine, "the exported skater's controller did not load")
            assertEquals(emptyList<String>(), errorsIn(engine.logger), "ERROR logs while the game ran (disabled passes: $disabled)")
        } finally {
            runCatching { engine.destroy() }
            runCatching { window.device.close() }
            glfwDestroyWindow(window.glfwWindow)
        }
        // With the Khronos layer on (:testGpu asks for it), the run and the device's close raise no message
        assertEquals(validationErrors, VulkanDevice.validationErrors, "Vulkan validation errors (see the skate.rhi.vulkan log)")
    }

    private fun assertExportedSettings(packed: Project) {
        assertEquals(EDITED_PHYSICS_FPS, packed.physicsFPS)
        assertEquals(EDITED_DESCRIPTION, packed.description)
        assertFalse(File(packed.defaultScene).isAbsolute, "machine path in the exported project: ${packed.defaultScene}")
    }

    private companion object {
        const val VK_PROJECT = "LifecycleVulkan"
        const val GAME_W = 640
        const val GAME_H = 360
        val KNOWN_ISSUES = mapOf<String, String>()

        fun isKnownIssue(text: String) = text.replace('\\', '/').let { t -> KNOWN_ISSUES.keys.any { it in t } }

        fun errorsIn(logger: LoggerService) = logger.logs.filter { it.level == LogLevel.ERROR }
            .map { "${it.source}: ${it.message}" }.filterNot(::isKnownIssue)

        const val DT = 1f / 60f

        /** Longest silence between two export progress updates before the wait calls the export hung. */
        const val EXPORT_STALL_MS = 180_000L
        const val EDITED_PHYSICS_FPS = 120
        const val EDITED_DESCRIPTION = "edited in QA-14"
        const val ADDED_OBJECT = "Added by QA-14"

        fun headlessAssets(serializer: Serializer, logger: LoggerService): AssetsManager =
            spyk(AssetsManager(serializer, logger, referenceOnly = true)).also { assets ->
                every { assets.getSound(any()) } answers {
                    (callOriginal() as SoundBuffer).let { SoundBuffer(it.filePath).apply { bufferId = 1 } }
                }
            }
    }
}
