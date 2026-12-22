package com.pafoid.skate.engine.launcher

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.loaders.clipName
import com.pafoid.skate.engine.assets.pack.ByteArrayPackSource
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.JobSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.ExportOptions
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.engine.utils.ProjectExporter
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.showcase.FeatureShowcase
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.lwjgl.assimp.Assimp
import org.lwjgl.system.MemoryUtil
import java.io.File
import java.nio.ByteBuffer

private const val SCRIPTS_DIR = "Assets/Scripts"

/**
 * A new default-template project exported with the default options must start: every top-level model and clip of the
 * default scene is imported from game.bin with Assimp from memory. With an empty format hint `rail.obj` (comments
 * first) failed with "No suitable reader found". The other lifecycle tests stub `AssetsManager.resolveModel`.
 *
 * Kept fast: the project references the engine defaults instead of copying them, and the template's scripts
 * are removed before the export. A copy packs under its `engine:` reference with the engine's bytes, so the packed
 * models and clips are the same; the scripts only cost a Kotlin compile and are not models or clips.
 */
class ExportedGameModelsTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun DefaultTemplateExport_EveryModelAndClipImportsFromThePack() {
        val logger = LoggerService().also { it.consoleSink = { _, _ -> } }
        val serializer = Serializer()
        val events = EventSystem(logger)
        val systems = SystemManager()
        // No GL: the editor side never builds meshes or textures here.
        val assets = spyk(AssetsManager(serializer, logger)).also { a ->
            every { a.loadModel(any<String>()) } answers { `3dModel`(firstArg(), skeleton = TestHumanoid.skeleton()) }
            every { a.getTexture(any()) } answers { Texture(filePath = firstArg()) }
            every { a.loadAnimationSync(any()) } answers { firstArg<String>().let { Animation(clipName(it), emptyList(), 1f, it) } }
            every { a.getSound(any()) } answers { SoundBuffer(firstArg()).apply { bufferId = 1 } }
        }
        val sceneManager = SceneManager(assets, events, serializer, systems, logger)
        val engine = mockk<Engine>(relaxed = true).also {
            every { it.assetsManager } returns assets
            every { it.sceneManager } returns sceneManager
            every { it.serializer } returns serializer
            every { it.eventSystem } returns events
            every { it.logger } returns logger
            every { it.systemManager } returns systems
            every { it.jobSystem } returns JobSystem(logger = logger)
        }
        every { engine.prefabsGenerator } returns PrefabsGenerator(engine)

        val projects = ProjectManager(engine)
        val created = projects.createProject("Repro", File(dir, "Workspace").also { it.mkdirs() }, NewProjectSettings(template = "feature-showcase", copyEngineDefaults = false))
        assertTrue(created.isSuccess, created.exceptionOrNull()?.toString())
        val project = projects.currentProject!!
        val scripts = File(File(project.projectPath).parentFile, SCRIPTS_DIR)
        assertTrue(scripts.isDirectory && scripts.deleteRecursively(), "template scripts removed from $scripts")
        val out = File(dir, "Export")
        val result = ProjectExporter(logger).export(project, ExportOptions(target = ExportTarget.PACK_ONLY, outputDir = out.path))
        assertTrue(result.success, "$result")
        projects.closeProject()

        val bin = File(out, "game.bin").readBytes()
        val (atlas, headerSize) = readFileHeader(ByteArrayPackSource(bin))
        val (packed, _) = loadProjectAndIcon(ByteArrayPackSource(bin), atlas!!, headerSize)
        val resolver = AssetsResolver(serializer, logger).apply { initialize(atlas, bin, headerSize) }
        serializer.assetPaths.apply { projectRoot = null; pack = resolver }
        val scene = resolver.resolve<Scene>(packed!!.defaultScene)
        assertNotNull(scene, "default scene in the pack")

        // Nested too: the showcase groups its objects under their area (SMP-31).
        val objects = generateSequence(scene!!.children.toList()) { level ->
            level.flatMap { it.children }.ifEmpty { null }
        }.flatten().toList()
        val models = objects.mapNotNull { it.getComponent<RenderComponent>()?.model?.path }.distinct()
        val clips = objects.flatMap { it.getComponent<Animator>()?.animations.orEmpty().map { a -> a.path } }.distinct()
        assertTrue(EngineDefaults.Models.RAIL in models, "the default scene has the rail that crashed: $models")
        assertTrue(clips.any { it.endsWith(FeatureShowcase.IK_CURVE_CLIP) }, "the showcase's .skanim clip (ANI-32): $clips")
        fun packed(path: String, load: (ByteBuffer) -> String?): String? {
            val bytes = resolver.resolveBytes(path) ?: return "$path: not in the pack"
            val buffer = MemoryUtil.memAlloc(bytes.size).put(bytes).flip()
            return try {
                load(buffer)
            } catch (e: Exception) {
                "$path: ${e.message}"
            } finally {
                MemoryUtil.memFree(buffer)
            }
        }
        val modelFailures = models.mapNotNull { path ->
            packed(path) { buffer ->
                val imported = AssimpLoader.importFromMemory(buffer, path, AssimpLoader.IMPORT_FLAGS)
                if (imported == null) "$path: ${Assimp.aiGetErrorString()}" else null.also { Assimp.aiReleaseImport(imported) }
            }
        }
        // Clips load as the game loads them: Assimp files and .skanim JSON.
        val clipFailures = clips.mapNotNull { path ->
            packed(path) { buffer -> null.also { AnimationLoader().loadAnimations(buffer, path).single() } }
        }
        val failures = modelFailures + clipFailures
        assertEquals(emptyList<String>(), failures, "models and clips the exported game cannot load")
        assertTrue(models.size >= 5, "default scene models: $models")
    }

    @Test
    fun FormatHint_IsTheLowercasedExtension() {
        assertEquals("obj", AssimpLoader.formatHint(EngineDefaults.Models.RAIL))
        assertEquals("glb", AssimpLoader.formatHint("Assets\\Models\\James.GLB"))
        assertEquals("fbx", AssimpLoader.formatHint("engine:Animations/idle phone.fbx"))
        assertEquals("", AssimpLoader.formatHint("Models/noext"))
        assertEquals("", AssimpLoader.formatHint("folder.v2/noext"), "a dot in a folder name is not an extension")
    }
}
