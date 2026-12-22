package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.loading.LoadingRunner
import com.pafoid.skate.editor.loading.WorkerStepExecutor
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.project.ProjectLifecycle
import com.pafoid.skate.editor.project.SceneTabs
import com.pafoid.skate.editor.systems.DecodedScenes
import com.pafoid.skate.editor.systems.PreparedProject
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.loading.FakeAssetCodec
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class OpenAssetPrefetchTest {
    @AfterEach
    fun resetViews() = EditorViews.reset()

    @TempDir
    lateinit var project: File

    private val events = EventSystem()
    private val paths by lazy { AssetPaths().apply { projectRoot = project } }
    private val serializer by lazy { Serializer(paths) }
    private var codec = FakeAssetCodec()
    private val assets by lazy { AssetsManager(serializer, mockk<LoggerService>(relaxed = true), codec) }
    private val sceneManager by lazy { SceneManager(assets, events, serializer, mockk(relaxed = true), mockk(relaxed = true)) }
    private val executor = WorkerStepExecutor()
    private val loading = LoadingRunner(events, executor)
    private val undo = UndoRedoManager(events, LoggerService())
    private val engine by lazy {
        mockk<Engine>(relaxed = true).also {
            every { it.eventSystem } returns events
            every { it.sceneManager } returns sceneManager
            every { it.serializer } returns serializer
            every { it.assetsManager } returns assets
            every { it.runtimePlaying } returns false
            every { it.logger } returns LoggerService()
            every { it.jobSystem.isMainThread() } returns true
        }
    }

    @AfterEach
    fun tearDown() = executor.shutdown()

    private val main get() = Thread.currentThread().name

    private fun level(skyTexture: String = "Assets/Textures/sky_hdri.png") = Scene("Level").apply {
        listOf(skyTexture, "Assets/Models/james.glb", "Assets/Textures/james.png")
            .forEach { File(project, it).apply { parentFile.mkdirs(); writeText("x") } }
        addComponent(EnvironmentComponent(skyTexture = Texture(filePath = skyTexture)))
        addChild(GameObject("James").addComponent(RenderComponent(
            model = `3dModel`(path = "Assets/Models/james.glb"),
            material = Material(baseColorTexture = Texture(filePath = "Assets/Textures/james.png")),
        )))
    }

    private fun assertDecodedOffMainAndUploadedOnMain(textures: Int, models: Int) {
        assertEquals(setOf(WorkerStepExecutor.WORKER), codec.decodeThreads(), "decodes: ${codec.calls}")
        assertEquals(textures, codec.ops("uploadTexture").size)
        assertEquals(models, codec.ops("buildModel").size)
        assertTrue((codec.ops("uploadTexture") + codec.ops("buildModel")).all { it.second == main })
    }

    private fun sceneHandler() {
        val editorCamera = mockk<EditorCamera>(relaxed = true).also {
            every { it.camera } returns CameraComponent()
            every { it.transform } returns Transform()
        }
        val projects = mockk<ProjectManager>(relaxed = true)
        SceneTabs(engine, projects, editorCamera, EditorSession(engine, projects, undo), loading).start()
    }

    private fun projectHandler(projectFile: File, scenes: List<Scene>, opens: Boolean = true) {
        val projectManager = mockk<ProjectManager>(relaxed = true).also {
            every { it.hasProject() } returns false
            every { it.prepareProject(projectFile) } returns PreparedProject(mockk(relaxed = true), DecodedScenes(scenes, emptyList()), paths)
            every { it.openProjectFile(projectFile, any()) } answers {
                if (opens) sceneManager.openScenes(secondArg<PreparedProject>().scenes.scenes)
                opens
            }
        }
        ProjectLifecycle(
            engine, projectManager, mockk(relaxed = true), mockk(relaxed = true), loading,
            session = EditorSession(engine, projectManager, undo),
        ).also { it.start() }
    }

    @Test
    fun OpenScene_DecodesTexturesAndModelsOffTheMainThread() {
        sceneHandler()
        val file = File(project, "Scenes/Level.scene").apply { parentFile.mkdirs(); writeText(serializer.encodeFile(FileKind.SCENE, level())) }

        EditorViews.scenes.openFile(file)
        executor.runAll()

        assertDecodedOffMainAndUploadedOnMain(textures = 2, models = 1)
        val opened = sceneManager.currentScene!!
        assertEquals("Level", opened.name)
        assertEquals(File(project, "Assets/Models/james.glb").absolutePath, opened.children.single().getComponent<RenderComponent>()!!.model!!.path)
        assertEquals(0, assets.prefetchedCount)
    }

    @Test
    fun OpenProject_DecodesEveryScenesAssetsOffTheMainThread() {
        val projectFile = File(project, "Game.skateproject").apply { writeText("{}") }
        projectHandler(projectFile, listOf(level(), level("Assets/Textures/night.png").apply { name = "Night" }))

        EditorViews.project.open(projectFile.absolutePath)
        executor.runAll()

        // sky_hdri, night, james.png (shared) and james.glb (shared)
        assertDecodedOffMainAndUploadedOnMain(textures = 3, models = 1)
        assertEquals(listOf("Level", "Night"), sceneManager.openScenes.map { it.name })
        assertFalse(loading.isRunning)
    }

    @Test
    fun OpenProject_Refused_DiscardsThePrefetch() {
        codec = FakeAssetCodec(fail = setOf("broken.png"))
        val projectFile = File(project, "Game.skateproject").apply { writeText("{}") }
        projectHandler(projectFile, listOf(level("Assets/Textures/broken.png")), opens = false)

        EditorViews.project.open(projectFile.absolutePath)
        executor.runAll()

        assertTrue(sceneManager.openScenes.isEmpty())
        // The failed decode was dropped with the rest: asking again decodes again instead of replaying the failure.
        RhiContext.device = FakeRhiDevice() // the failed load falls back to the bundled default texture
        try {
            assets.getTexture("Assets/Textures/broken.png")
        } finally {
            RhiContext.device = null
        }
        assertEquals(2, codec.ops("decodeTexture").count { it.first.endsWith("broken.png") })
        assertEquals(0, assets.prefetchedCount)
    }
}
