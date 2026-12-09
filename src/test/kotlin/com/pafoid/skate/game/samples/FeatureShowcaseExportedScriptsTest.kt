package com.pafoid.skate.game.samples

import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.editor.vcs.VcsAuthor
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.PrecompiledKotlinScriptHost
import com.pafoid.skate.engine.scripting.host.PrecompiledScripts
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * SCR-19 (TLG-12 §6 slice 9): an exported Feature Showcase runs its Kotlin scripts from the classes the export
 * compiled, with no compiler, and its Lua script from the pack. The project folder is deleted before the game starts.
 */
class FeatureShowcaseExportedScriptsTest {

    private val prefabs = run {
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
            every { it.loadAnimationSync(any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
            every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
        }
        val engine = mockk<Engine>(relaxed = true)
        every { engine.assetsManager } returns assets
        every { engine.logger } returns LoggerService()
        PrefabsGenerator(engine)
    }

    @Test
    fun ExportedShowcase_RunsItsScriptsFromPrecompiledClasses() {
        // Not @TempDir: copied bundled assets can stay locked on Windows and fail JUnit's cleanup.
        val dir = Files.createTempDirectory("showcase-scripts").toFile()
        try {
            val project = ProjectCreator(Serializer(), author = { VcsAuthor("Test", "test@example.com") })
                .create("Showcase", dir, NewProjectSettings(FeatureShowcaseTemplate.ID, copyEngineDefaults = false), prefabs)
                .getOrThrow()
            val out = File(dir, "out")
            assertTrue(AssetsPacker(LoggerService()).pack(project, outputDir = out))
            val bin = File(dir, "game.bin").also { File(out, AssetsPacker.BIN_FILE).copyTo(it) }
            File(project.projectPath).parentFile.deleteRecursively()

            val paths = AssetPaths().apply { pack = openPack(bin) }
            val index = PrecompiledScripts.decodeIndex(paths.readBytes(PrecompiledScripts.INDEX_PATH)!!)
            assertEquals(3, index.size, "the showcase's three .kts scripts: $index")

            val serializer = Serializer(paths)
            val packedProject = serializer.decodeFile<Project>(FileKind.PROJECT, paths.readText(File(project.projectPath).name)!!)
            val scene = serializer.decodeFile<Scene>(FileKind.SCENE, paths.readText(packedProject.defaultScene)!!)
            val components = scripted(scene)
            assertEquals(
                setOf(FeatureShowcase.SEED_SCRIPT, FeatureShowcase.INPUT_SCRIPT, FeatureShowcase.VEHICLE_SCRIPT, FeatureShowcase.PICKER_SCRIPT),
                components.map { File(it.path).name }.toSet(),
            )

            // The exported game's script hosts with no compiler behind the Kotlin one.
            val kotlin = PrecompiledKotlinScriptHost(paths::readBytes)
            val errors = mutableListOf<ScriptError>()
            val runtime = ScriptRuntime(
                ScriptHostRegistry().apply { register(kotlin); register(LuaScriptHost()) },
                sceneRoot = { scene },
                onError = { errors += it },
                readSource = paths::readText,
            )
            repeat(3) { runtime.update(components, 1f / 60f) }

            assertEquals(emptyList(), errors)
            assertEquals(3, kotlin.precompiledLoads)
            assertTrue(!runtime.isCompiling)
        } finally {
            dir.deleteRecursively()
        }
    }

    /** The scene's script components, bound to their entities as when the game starts the scene. */
    private fun scripted(root: GameObject): List<ScriptComponent> =
        listOfNotNull(root.getComponent<ScriptComponent>()?.also { it.init(root) }) + root.children.flatMap(::scripted)

    private fun openPack(bin: File): AssetsResolver {
        val bytes = bin.readBytes()
        val header = ByteBuffer.wrap(bytes, 0, 4).int + 4
        val atlas = Serializer().decode<Atlas>(bytes.copyOfRange(4, header).toString(Charsets.UTF_8))
        return AssetsResolver(Serializer(), LoggerService()).also { it.initialize(atlas, bytes, header) }
    }
}
