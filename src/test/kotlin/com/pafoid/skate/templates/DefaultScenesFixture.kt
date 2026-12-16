package com.pafoid.skate.templates

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.project.Project
import io.mockk.every
import io.mockk.mockk
import java.io.File

/**
 * A relaxed [AssetsManager] for scenes built headless. Each model (one root bone, so animators bind), clip and
 * texture carries the path it was asked for.
 */
fun pathEchoAssets(): AssetsManager = mockk<AssetsManager>(relaxed = true).also {
    every { it.loadModel(any()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
    every { it.loadAnimationSync(any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
    every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
}

/** A relaxed [AssetsManager] that gives the same empty rigged model, "walking" clip and blank texture for any path. */
fun blankAssets(): AssetsManager = mockk<AssetsManager>(relaxed = true).also {
    every { it.loadModel(any()) } returns `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
    every { it.loadAnimationSync(any()) } returns Animation("walking", emptyList(), 1f, "walking.fbx")
    every { it.getTexture(any()) } returns Texture()
}

/** A [PrefabsGenerator] over a relaxed engine whose only real service is [assets]. */
fun prefabsOver(assets: AssetsManager): PrefabsGenerator =
    PrefabsGenerator(mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets })

/**
 * A relaxed engine wired as a running editor's for [com.pafoid.skate.editor.systems.ProjectManager]: these
 * services, and a [PrefabsGenerator] over itself.
 */
@Suppress("LongParameterList")
fun editorEngine(
    assets: AssetsManager,
    sceneManager: SceneManager,
    serializer: Serializer,
    events: EventSystem,
    logger: LoggerService,
    systems: SystemManager,
): Engine = mockk<Engine>(relaxed = true).also { engine ->
    every { engine.assetsManager } returns assets
    every { engine.sceneManager } returns sceneManager
    every { engine.serializer } returns serializer
    every { engine.eventSystem } returns events
    every { engine.logger } returns logger
    every { engine.systemManager } returns systems
    val prefabs = PrefabsGenerator(engine)
    every { engine.prefabsGenerator } returns prefabs
}

/**
 * The engine services a test runs a saved scene on, headless: a real [SceneManager], [SystemManager],
 * [Serializer] and [EventSystem] over [assets], and a relaxed [engine] that returns them. [load] writes the default
 * scenes into [dir] as a new project does and opens one of them as the editor's Play does.
 */
class DiskSceneRig(
    val dir: File,
    val assets: AssetsManager = pathEchoAssets(),
    val events: EventSystem = EventSystem(),
    val logger: LoggerService = LoggerService(),
) {
    val serializer = Serializer()
    val systems = SystemManager()
    val sceneManager = SceneManager(assets, events, serializer, systems, logger)
    val engine: Engine = mockk<Engine>(relaxed = true).also {
        every { it.assetsManager } returns assets
        every { it.sceneManager } returns sceneManager
        every { it.logger } returns logger
    }
    val scenesDir = File(dir, "Scenes")

    /** Writes the skate game's and the Feature Showcase's scenes under [scenesDir], then closes what that opened. */
    fun writeDefaultScenes() {
        PrefabsGenerator(engine).apply { projectAssetsDir = File(dir, "Assets").path + File.separator }
            .createDefaultScenes(serializer, scenesDir)
        sceneManager.closeAllScenes()
    }

    /** Reads [sceneName] back from [scenesDir]. */
    fun read(sceneName: String = PrefabsGenerator.DEFAULT_SCENE): Scene =
        serializer.decodeFile<Scene?>(FileKind.SCENE, File(scenesDir, "$sceneName.scene").readText())!!

    /** Adds [running] to [systems] and starts them, then reads [sceneName] from disk and opens it. */
    fun open(sceneName: String = PrefabsGenerator.DEFAULT_SCENE, running: List<System>): Scene {
        running.forEach { systems.addSystem(it) }
        systems.start()
        return read(sceneName).also { sceneManager.openScenes(listOf(it)) }
    }

    /** [writeDefaultScenes], then [open]. */
    fun load(sceneName: String = PrefabsGenerator.DEFAULT_SCENE, running: List<System>): Scene {
        writeDefaultScenes()
        return open(sceneName, running)
    }

    /** One frame of Play, as `Engine.updateRunningState`: the systems, then the scene. */
    fun step(scene: Scene, dt: Float = 1f / 60f) {
        systems.update(dt)
        scene.isRunning = true
        scene.update(dt)
    }
}

/** What `PrefabsGenerator.createDefaultScenes` used to give a new project. */
fun PrefabsGenerator.createDefaultScenes(serializer: Serializer, scenesDir: File): List<Scene> {
    val projectDir = scenesDir.absoluteFile.parentFile
    val ctx = TemplateContext(projectDir, projectDir.name, NewProjectSettings())
    val files = ProjectFiles(serializer, projectDir)
    scenesDir.mkdirs()
    return files.inProject {
        listOf(SkateGameTemplate, FeatureShowcaseTemplate).flatMap { it.buildScenes(ctx, this) }
    }.onEach { files.writeScene(scenesDir, it.name, it) }
}

fun ProjectManager.createWithShowcase(
    engine: Engine, serializer: Serializer, name: String, parent: File, settings: NewProjectSettings = NewProjectSettings(),
): Result<Project> {
    val created = createProject(name, parent, settings)
    if (created.isFailure) return created
    val project = created.getOrThrow()
    val projectDir = project.getProjectDirectory()
    val ctx = TemplateContext(projectDir, name, settings)
    addShowcaseFiles(ctx)
    val files = ProjectFiles(serializer, projectDir)
    val showcase = files.inProject { FeatureShowcaseTemplate.buildScenes(ctx, engine.prefabsGenerator) }.single()
    val path = files.writeScene(ctx.scenesDir, showcase.name, showcase).path
    files.writeProject(project.copy(scenesPath = project.scenesPath + path))
    closeProject()
    return if (openProjectFile(project.getProjectFile())) Result.success(currentProject!!)
    else Result.failure(IllegalStateException("could not reopen $name"))
}

/**
 * Writes the Feature Showcase's files into a project that already exists. Its actions are merged into the project's
 * actions file, not written over it, so the project keeps its own actions (the instructions toggle among them).
 */
fun addShowcaseFiles(ctx: TemplateContext) {
    val file = File(ctx.projectDir, ProjectActionSet.DEFAULT_PATH)
    val before = file.takeIf { it.isFile }?.let { ProjectActionSet.fromJson(it.readText()) } ?: ProjectActionSet()
    FeatureShowcaseTemplate.writeFiles(ctx)
    val showcase = ProjectActionSet.fromJson(file.readText())
    val merged = showcase.contexts.fold(showcase.actions.fold(before) { set, a -> set.withAction(a) }) { set, c -> set.withContext(c) }
    file.writeText(merged.toJson())
}
