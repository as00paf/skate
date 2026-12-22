package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.SceneScripts
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.io.File
import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ScriptRenameTest {
    @TempDir
    lateinit var dir: File

    private val root by lazy { File(dir, "Game").also { ProjectLayout.create(it) } }
    private val paths by lazy { AssetPaths().apply { projectRoot = root.absoluteFile } }

    private fun script(name: String, text: String = "function onUpdate(ctx, dt) ctx.log.info('tick') end"): File =
        File(ProjectLayout.assetsDir(root), "Scripts/$name").apply { parentFile.mkdirs(); writeText(text) }

    private fun saveScene(script: File): File {
        val scene = Scene("Main").apply {
            val component = ScriptComponent(script.absolutePath, mutableMapOf("speed" to "2"))
            addChild(GameObject("Spinner").addComponent(Transform()).addComponent(component))
        }
        return File(ProjectLayout.scenesDir(root), "Main.scene").apply {
            parentFile.mkdirs()
            writeText(Serializer(paths).encodeFile(FileKind.SCENE, scene))
        }
    }

    private fun load(sceneFile: File, serializer: Serializer = Serializer(paths)): Scene =
        serializer.decodeFile(FileKind.SCENE, sceneFile.readText())

    private fun Scene.script(): ScriptComponent =
        requireNotNull(children.single().getComponent<ScriptComponent>()) {
            "the scene's object has no ScriptComponent"
        }

    private fun File.normalized(): String = absoluteFile.normalize().path

    @ParameterizedTest
    @ValueSource(strings = ["kts", "kt", "lua", "ts", "js"])
    fun SavedScene_StoresTheScriptGuid_AndFollowsARename(extension: String) {
        val source = script("Spin.$extension")
        val sceneFile = saveScene(source)
        val guid = AssetMeta.read(source)?.guid?.value
        assertNotNull(guid, "saving gave the script a sidecar")
        assertTrue(sceneFile.readText().contains("\"$guid\""), "saved as its GUID")
        assertFalse(sceneFile.readText().contains("Spin.$extension"), "no path to the script is saved")

        val renamed = File(source.parentFile, "Turn.$extension")
        assertTrue(AssetRegistry(root).also { it.scan() }.move(source, renamed))

        val component = load(sceneFile).script()
        assertEquals(renamed.normalized(), File(component.path).normalized())
        assertEquals(mapOf("speed" to "2"), component.properties, "the script's properties are untouched")
    }

    @Test
    fun RenamedScript_ReopenedScene_StillRunsTheScript() {
        val sceneFile = saveScene(script("Spin.lua"))
        val moved = File(ProjectLayout.assetsDir(root), "Gameplay/Turn.lua").apply { parentFile.mkdirs() }
        val source = File(ProjectLayout.assetsDir(root), "Scripts/Spin.lua")
        assertTrue(AssetRegistry(root).also { it.scan() }.move(source, moved))

        val scene = load(sceneFile).apply { children.forEach { obj -> obj.components.forEach { it.init(obj) } } }
        val logger = LoggerService()
        val hosts = ScriptHostRegistry().apply { register(LuaScriptHost()) }
        val runner = SceneScripts(scene, projectRoot = { root }, logger = logger, hosts = hosts)
        scene.start()
        runner.update(1f / 60f)
        runner.close()

        assertEquals(emptyList(), runner.errors, "the moved script is found")
        assertEquals(listOf("tick"), logger.logs.map { it.message.substringAfter("] ") })
    }

    @Test
    fun SaveLoadSave_IsStable() {
        val sceneFile = saveScene(script("Spin.lua"))
        val first = sceneFile.readText()
        assertEquals(first, Serializer(paths).encodeFile(FileKind.SCENE, load(sceneFile)))
    }

    @Test
    fun ExportedGame_ResolvesTheScriptGuid_ThroughThePacksTable() {
        val sceneFile = saveScene(script("Spin.lua"))
        val projectFile = File(root, "Game.skateproject").apply { writeText("{}") }
        val project = Project(
            name = "Game", projectPath = projectFile.absolutePath,
            defaultScene = sceneFile.absolutePath, scenesPath = listOf(sceneFile.absolutePath),
        )
        val out = File(dir, "out")
        val packer = AssetsPacker(LoggerService(), gameStringsDir = File(dir, "no-strings"))
        assertTrue(packer.pack(project, outputDir = out))
        root.renameTo(File(dir, "Hidden"))

        val bin = File(out, AssetsPacker.BIN_FILE).readBytes()
        val headerSize = ByteBuffer.wrap(bin.copyOfRange(0, Int.SIZE_BYTES)).int + Int.SIZE_BYTES
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(Int.SIZE_BYTES, headerSize).toString(Charsets.UTF_8))
        val game = AssetPaths().apply {
            pack = AssetsResolver(Serializer(), LoggerService()).apply { initialize(atlas, bin, headerSize) }
            engineDefaults = EngineDefaultResolver(File(dir, "no-engine"))
        }
        val text = game.readText("Scenes/Main.scene") ?: error("scene not packed: ${atlas.values.flatten()}")
        val path = Serializer(game).decodeFile<Scene>(FileKind.SCENE, text).script().path
        assertEquals("Assets/Scripts/Spin.lua", path)
        assertNotNull(game.readText(path), "the game reads the script from the pack")
    }
}
