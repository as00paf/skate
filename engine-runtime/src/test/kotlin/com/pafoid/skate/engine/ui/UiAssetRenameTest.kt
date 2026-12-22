package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

class UiAssetRenameTest {
    @TempDir
    lateinit var dir: File

    private val project by lazy { File(dir, "Game").also { ProjectLayout.create(it) }.absoluteFile }
    private val logo by lazy { asset("Textures/logo.png") }
    private val font by lazy { asset("Fonts/title.ttf") }
    private val sceneFile by lazy { File(ProjectLayout.scenesDir(project), "Menu.scene") }

    private fun asset(relative: String): File =
        File(ProjectLayout.assetsDir(project), relative).apply { parentFile.mkdirs(); writeText(relative) }

    private fun serializer() = Serializer(AssetPaths().apply { projectRoot = project })

    private fun menu() = Scene("Menu").apply {
        addChild(GameObject("Logo").addComponent(UIImageComponent(texturePath = logo.absolutePath)))
        addChild(GameObject("Title").addComponent(UITextComponent("menu.title", fontPath = font.absolutePath)))
        val code = UITextComponent("menu.code", fontPath = EngineDefaults.Fonts.VICTOR_MONO)
        addChild(GameObject("Code").addComponent(code))
    }

    private fun save(): String = serializer().encodeFile(FileKind.SCENE, menu()).also {
        sceneFile.parentFile.mkdirs()
        sceneFile.writeText(it)
    }

    private fun Scene.texturePath() = findFirstByName("Logo")?.getComponent<UIImageComponent>()?.texturePath
    private fun Scene.fontPath(name: String) = findFirstByName(name)?.getComponent<UITextComponent>()?.fontPath
    private fun File.normalized() = absoluteFile.normalize().path

    @Test
    fun SavedMenu_StoresTheImageAndFontGuids_EngineFontStaysAReference() {
        val saved = save()

        val logoGuid = requireNotNull(AssetMeta.read(logo)) { "logo has no .meta" }.guid.value
        val fontGuid = requireNotNull(AssetMeta.read(font)) { "font has no .meta" }.guid.value
        assertTrue(saved.contains("\"$logoGuid\""), saved)
        assertTrue(saved.contains("\"$fontGuid\""), saved)
        assertFalse(saved.contains("logo.png") || saved.contains("title.ttf"), "no paths saved: $saved")
        assertTrue(saved.contains("\"${EngineDefaults.Fonts.VICTOR_MONO}\""), saved)
    }

    @Test
    fun RenamedImageAndFont_ReopenedMenu_FindsThemAtTheirNewPaths() {
        save()
        val registry = AssetRegistry(project).also { it.scan() }
        val renamedLogo = File(logo.parentFile, "Branding/game-logo.png").apply { parentFile.mkdirs() }
        val renamedFont = File(font.parentFile, "headline.ttf")

        assertTrue(registry.move(logo, renamedLogo))
        assertTrue(registry.move(font, renamedFont))

        val reopened = serializer().decodeFile<Scene>(FileKind.SCENE, sceneFile.readText())
        val texturePath = requireNotNull(reopened.texturePath()) { "no texture path" }
        val fontPath = requireNotNull(reopened.fontPath("Title")) { "no font path" }
        assertEquals(renamedLogo.normalized(), File(texturePath).normalized())
        assertEquals(renamedFont.normalized(), File(fontPath).normalized())
    }

    @Test
    fun ExportedGame_ResolvesTheImageAndFontGuids_ThroughThePacksTable() {
        save()
        val projectFile = File(project, "Game.skateproject").apply { writeText("{}") }
        val game = Project(
            name = "Game", projectPath = projectFile.absolutePath,
            defaultScene = sceneFile.absolutePath, scenesPath = listOf(sceneFile.absolutePath),
        )
        val out = File(dir, "out")
        assertTrue(AssetsPacker(LoggerService(), gameStringsDir = File(dir, "no-strings")).pack(game, outputDir = out))
        project.renameTo(File(dir, "Hidden"))

        val bin = File(out, AssetsPacker.BIN_FILE).readBytes()
        val headerSize = ByteBuffer.wrap(bin.copyOfRange(0, Int.SIZE_BYTES)).int + Int.SIZE_BYTES
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(Int.SIZE_BYTES, headerSize).toString(Charsets.UTF_8))
        val paths = AssetPaths().apply {
            pack = AssetsResolver(Serializer(), LoggerService()).apply { initialize(atlas, bin, headerSize) }
            engineDefaults = EngineDefaultResolver(File(dir, "no-engine"))
        }
        val text = paths.readText("Scenes/Menu.scene") ?: error("scene not packed: ${atlas.values.flatten()}")
        val menu = Serializer(paths).decodeFile<Scene>(FileKind.SCENE, text)

        assertEquals("Assets/Textures/logo.png", menu.texturePath())
        assertEquals("Assets/Fonts/title.ttf", menu.fontPath("Title"))
        assertNotNull(paths.readBytes("Assets/Textures/logo.png"), "the image named only by GUID is packed")
        assertNotNull(paths.readBytes("Assets/Fonts/title.ttf"), "the font named only by GUID is packed")
    }
}
