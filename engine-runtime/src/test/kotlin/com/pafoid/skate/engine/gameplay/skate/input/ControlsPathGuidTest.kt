package com.pafoid.skate.engine.gameplay.skate.input

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.SkateTrickInputComponent
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.gameplay.skate.prefabs.Skater
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

class ControlsPathGuidTest {
    @TempDir
    lateinit var dir: File

    private val projectDir by lazy { File(dir, "Game").also { ProjectLayout.create(it) } }
    private val editor by lazy {
        AssetPaths().apply { projectRoot = projectDir.absoluteFile; engineDefaults = EngineDefaultResolver() }
    }

    @AfterEach
    fun tearDown() {
        CharacterConfigs.reader = null
    }

    private fun controlsFile(name: String = "pro.character.json"): File =
        File(ProjectLayout.typeDir(projectDir, AssetFolder.DATA), name).apply {
            parentFile.mkdirs()
            writeText("""{"controls":{"flick_it":{"flick":{"windowSec":0.3}}}}""")
        }

    private fun sceneWith(controlsPath: String) = Scene("Main").apply {
        val input = SkateTrickInputComponent(schemeId = "flick_it", controlsPath = controlsPath)
        addChild(GameObject("Skater").addComponent(input))
    }

    private fun saveScene(scene: Scene): File = File(ProjectLayout.scenesDir(projectDir), "Main.scene").apply {
        parentFile.mkdirs()
        writeText(Serializer(editor).encodeFile(FileKind.SCENE, scene))
    }

    private fun File.normalized(): File = absoluteFile.normalize()

    private fun input(paths: AssetPaths, text: String): SkateTrickInputComponent =
        requireNotNull(Serializer(paths).decodeFile<Scene>(FileKind.SCENE, text).findFirstByName("Skater")) {
            "no Skater"
        }
            .requireComponent<SkateTrickInputComponent>()

    @Test
    fun SavedScene_StoresTheControlsGuid_AndLoadsItsPath() {
        val controls = controlsFile()
        val sceneFile = saveScene(sceneWith(controls.absolutePath))
        val guid = requireNotNull(AssetMeta.read(controls)) { "no meta" }.guid.value

        assertTrue(sceneFile.readText().contains(guid))
        assertFalse(sceneFile.readText().contains("pro.character.json"), "the file name is not saved")
        assertEquals(controls.normalized(), File(input(editor, sceneFile.readText()).controlsPath).normalized())
    }

    @Test
    fun RenamedControls_ReopenedScene_StillTunesTheScheme() {
        val controls = controlsFile()
        val sceneFile = saveScene(sceneWith(controls.absolutePath))
        val renamed = File(controls.parentFile, "Tuning/renamed.character.json")

        assertTrue(AssetRegistry(projectDir).also { it.scan() }.move(controls, renamed))

        CharacterConfigs.reader = { editor.readText(it) }
        val reopened = input(editor, sceneFile.readText())
        assertEquals(renamed.normalized(), File(reopened.controlsPath).normalized())
        assertEquals(0.3f, reopened.scheme.tricks.flick.windowSec)
    }

    @Test
    fun SceneLoadedBeforeTheRename_SavesTheGuidAgain() {
        val controls = controlsFile()
        val sceneFile = saveScene(sceneWith(controls.absolutePath))
        val guid = requireNotNull(AssetMeta.read(controls)) { "no meta" }.guid.value
        val loaded = Serializer(editor).decodeFile<Scene>(FileKind.SCENE, sceneFile.readText())

        val moved = File(controls.parentFile, "moved.character.json")
        assertTrue(AssetRegistry(projectDir).also { it.scan() }.move(controls, moved))
        saveScene(loaded)

        assertTrue(sceneFile.readText().contains(guid), "the stale path in memory is saved as its GUID")
    }

    @Test
    fun EngineDefaultControls_StayAnEngineReference() {
        val sceneFile = saveScene(sceneWith(Skater.CONFIG_PATH))

        assertTrue(sceneFile.readText().contains(Skater.CONFIG_PATH))
        val loaded = input(editor, sceneFile.readText()).controlsPath
        assertEquals(editor.absolute(Skater.CONFIG_PATH), loaded, "loaded as the engine file, like models")
        val reopened = Serializer(editor).decodeFile<Scene>(FileKind.SCENE, sceneFile.readText())
        assertTrue(saveScene(reopened).readText().contains(Skater.CONFIG_PATH), "saved again as the engine reference")
    }

    @Test
    fun ExportedGame_ResolvesTheControlsGuid_FromThePack() {
        val controls = controlsFile()
        val sceneFile = saveScene(sceneWith(controls.absolutePath))
        val projectFile = File(projectDir, "Game.skateproject").apply { writeText("{}") }
        val scene = sceneFile.absolutePath
        val project = Project(
            name = "Game", projectPath = projectFile.absolutePath, defaultScene = scene, scenesPath = listOf(scene),
        )
        val out = File(dir, "out")
        val packer = AssetsPacker(LoggerService(), gameStringsDir = File(dir, "no-strings"))
        assertTrue(packer.pack(project, outputDir = out))
        projectDir.renameTo(File(dir, "Hidden"))

        val game = openPack(out)
        CharacterConfigs.reader = { game.readText(it) }
        val loaded = input(game, requireNotNull(game.readText("Scenes/Main.scene")) { "no main scene" })
        assertEquals("Assets/Data/pro.character.json", loaded.controlsPath)
        assertEquals(0.3f, loaded.scheme.tricks.flick.windowSec)
    }

    private fun openPack(out: File): AssetPaths {
        val bin = File(out, AssetsPacker.BIN_FILE).readBytes()
        val headerSize = ByteBuffer.wrap(bin.copyOfRange(0, Int.SIZE_BYTES)).int + Int.SIZE_BYTES
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(Int.SIZE_BYTES, headerSize).toString(Charsets.UTF_8))
        val resolver = AssetsResolver(Serializer(), LoggerService()).apply { initialize(atlas, bin, headerSize) }
        return AssetPaths().apply { pack = resolver; engineDefaults = EngineDefaultResolver(File(dir, "no-engine")) }
    }
}

private inline fun <reified T : Component> GameObject.requireComponent(): T =
    requireNotNull(getComponent<T>()) { "$name has no ${T::class.simpleName}" }
