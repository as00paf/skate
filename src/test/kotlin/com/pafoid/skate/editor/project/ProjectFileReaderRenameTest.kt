package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

class ProjectFileReaderRenameTest {
    @TempDir
    lateinit var dir: File

    private val projectDir by lazy { File(dir, "Game").also { ProjectLayout.create(it) }.absoluteFile }
    private val projectFile by lazy { File(projectDir, "Game.skateproject") }
    private val main by lazy { scene("Main") }
    private val level by lazy { scene("Level2") }
    private val icon by lazy {
        File(ProjectLayout.typeDir(projectDir, AssetFolder.TEXTURES), "icon.png").apply {
            parentFile.mkdirs()
            writeBytes(PNG)
        }
    }

    private fun serializer() = Serializer(AssetPaths().apply { projectRoot = projectDir })

    private fun scene(name: String): File = File(ProjectLayout.scenesDir(projectDir), "$name.scene").apply {
        parentFile.mkdirs()
        writeText(serializer().encodeFile(FileKind.SCENE, Scene(name)))
    }

    private fun saveProject(project: Project = Project(
        name = "Game", projectPath = projectFile.path,
        defaultScene = main.path, scenesPath = listOf(main.path, level.path),
        iconPath = icon.path, splashPath = EngineDefaults.Textures.SPLASH_SCREEN,
    )) = projectFile.writeText(serializer().encodeFile(FileKind.PROJECT, project))

    private fun guid(file: File): String = requireNotNull(AssetMeta.read(file)) { "no .meta for $file" }.guid.value

    private fun File.normalized(): String = absoluteFile.normalize().path

    @Test
    fun SavedProject_StoresSceneAndIconGuids_EngineSplashStaysAReference() {
        saveProject()
        val root = Json.parseToJsonElement(projectFile.readText()).jsonObject

        assertEquals(FileKind.PROJECT.currentSchema, root.getValue("schema").jsonPrimitive.content.toInt())
        assertEquals(guid(main), root.getValue("defaultScene").jsonPrimitive.content)
        val scenes = root.getValue("scenesPath").jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf(guid(main), guid(level)), scenes)
        assertEquals(guid(icon), root.getValue("iconPath").jsonPrimitive.content)
        assertEquals(EngineDefaults.Textures.SPLASH_SCREEN, root.getValue("splashPath").jsonPrimitive.content)
    }

    @Test
    fun RenamedDefaultScene_ReopenedProject_OpensItAtItsNewPath() {
        saveProject()
        val registry = AssetRegistry(projectDir).also { it.scan() }
        val start = File(main.parentFile, "Start.scene")
        val logo = File(icon.parentFile, "logo.png")
        assertTrue(registry.move(main, start))
        assertTrue(registry.move(icon, logo))

        val project = ProjectFileReader.read(Serializer(), projectFile)

        assertEquals(start.normalized(), File(project.defaultScene).normalized())
        assertEquals(listOf(start.normalized(), level.normalized()), project.scenesPath.map { File(it).normalized() })
        assertEquals(logo.normalized(), File(project.iconPath).normalized())
        assertEquals(EngineDefaults.Textures.SPLASH_SCREEN, project.splashPath)
        assertTrue(File(project.defaultScene).isFile)
    }

    @Test
    fun OpenProject_DefaultSceneRenamedOutsideTheEditor_SavesTheGuidItWasLoadedWith() {
        saveProject()
        val open = ProjectFileReader.read(Serializer(), projectFile)
        val id = guid(main)
        val start = File(main.parentFile, "Start.scene")
        assertTrue(main.renameTo(start) && AssetMeta.sidecarOf(main).renameTo(AssetMeta.sidecarOf(start)))

        saveProject(open)

        val saved = Json.parseToJsonElement(projectFile.readText()).jsonObject
        assertEquals(id, saved.getValue("defaultScene").jsonPrimitive.content)
        val reopened = ProjectFileReader.read(Serializer(), projectFile)
        assertEquals(start.normalized(), File(reopened.defaultScene).normalized())
    }

    @Test
    fun AbsoluteScenesOfAnotherFolder_BecomeTheProjectsOwn_ButOneItDoesNotHaveKeepsItsPath() {
        val original = File(dir, "Original")
        val shared = File(original, "Extra/Main.scene").path
        val missing = File(original, "Extra/Missing.scene").path
        val own = File(projectDir, "Extra/Main.scene").apply { parentFile.mkdirs() }
        main.copyTo(own)
        saveProject(
            Project(
                name = "Game", projectPath = projectFile.path, defaultScene = shared,
                scenesPath = listOf(File(original, "Scenes/Main.scene").path, shared, missing),
            ),
        )

        val project = ProjectFileReader.read(Serializer(), projectFile)

        assertEquals(own.normalized(), project.defaultScene)
        assertEquals(listOf(main.normalized(), own.normalized(), missing), project.scenesPath)
    }

    @Test
    fun RenamedDefaultScene_ExportedGame_StartsInIt() {
        saveProject()
        val start = File(main.parentFile, "Start.scene")
        assertTrue(AssetRegistry(projectDir).also { it.scan() }.move(main, start))
        val project = ProjectFileReader.read(Serializer(), projectFile)

        val out = File(dir, "out")
        val packer = AssetsPacker(LoggerService(), gameStringsDir = File(dir, "no-strings"))
        assertTrue(packer.pack(project, outputDir = out))

        val bin = File(out, AssetsPacker.BIN_FILE).readBytes()
        val headerSize = ByteBuffer.wrap(bin.copyOfRange(0, Int.SIZE_BYTES)).int + Int.SIZE_BYTES
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(Int.SIZE_BYTES, headerSize).toString(Charsets.UTF_8))
        val game = AssetPaths().apply {
            pack = AssetsResolver(Serializer(), LoggerService()).apply { initialize(atlas, bin, headerSize) }
            engineDefaults = EngineDefaultResolver(File(dir, "no-engine"))
        }
        val projectText = requireNotNull(game.readText(projectFile.name)) { "project file not packed" }
        val packed = Serializer(game).decodeFile<Project>(FileKind.PROJECT, projectText)
        val startPath = AssetPaths.relativize(start.path, projectDir)
        assertEquals(startPath, packed.defaultScene)
        assertEquals(listOf(startPath, AssetPaths.relativize(level.path, projectDir)), packed.scenesPath)
        val text = requireNotNull(game.readText(packed.defaultScene)) { "the default scene is not packed" }
        assertEquals("Main", Serializer(game).decodeFile<Scene>(FileKind.SCENE, text).name)
    }

    private companion object {
        val PNG = java.util.Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
        )
    }
}
