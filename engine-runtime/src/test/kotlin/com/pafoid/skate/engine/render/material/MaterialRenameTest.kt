package com.pafoid.skate.engine.render.material

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

class MaterialRenameTest {
    @TempDir
    lateinit var dir: File

    private val project by lazy { File(dir, "Game").also { ProjectLayout.create(it) }.absoluteFile }
    private val brick by lazy { asset("Textures/brick.png") }
    private val sky by lazy { asset("Textures/sky.hdr") }
    private val spark by lazy { asset("Textures/spark.png") }
    private val material by lazy { File(ProjectLayout.assetsDir(project), "Materials/Brick.skmat") }
    private val sceneFile by lazy { File(ProjectLayout.scenesDir(project), "Yard.scene") }
    private val paths by lazy { AssetPaths().apply { projectRoot = project } }

    private fun asset(relative: String): File =
        File(ProjectLayout.assetsDir(project), relative).apply { parentFile.mkdirs(); writeText(relative) }

    private fun saveMaterial() {
        material.parentFile.mkdirs()
        val bricks = Material(baseColorTexture = Texture(filePath = brick.absolutePath))
        MaterialAsset.from(bricks, "Brick", project).save(material)
    }

    private fun yard() = Scene("Yard").apply {
        addComponent(EnvironmentComponent(skyTexture = Texture(filePath = sky.absolutePath)))
        val wall = RenderComponent(material = Material(), materialPath = material.absolutePath)
        addChild(GameObject("Wall").addComponent(wall))
        addChild(GameObject("Sparks").addComponent(ParticleEmitter(texturePath = spark.absolutePath)))
    }

    private fun save(): String {
        saveMaterial()
        return Serializer(paths).encodeFile(FileKind.SCENE, yard()).also {
            sceneFile.parentFile.mkdirs()
            sceneFile.writeText(it)
        }
    }

    private fun reopen(): Scene =
        Serializer(AssetPaths().apply { projectRoot = project }).decodeFile(FileKind.SCENE, sceneFile.readText())

    private fun guid(file: File): String = requireNotNull(AssetMeta.read(file)) { "no sidecar for $file" }.guid.value

    private fun Scene.wall(): RenderComponent = requireNotNull(findFirstByName("Wall")?.getComponent<RenderComponent>())
    private fun Scene.sparks(): ParticleEmitter =
        requireNotNull(findFirstByName("Sparks")?.getComponent<ParticleEmitter>())
    private fun Scene.skyPath(): String? = getComponent<EnvironmentComponent>()?.skyTexture?.filePath
    private fun File.normalized() = absoluteFile.normalize().path
    private fun String.normalized() = File(this).normalized()

    @Test
    fun SavedScene_StoresTheMaterialSkyAndParticleGuids_TheMaterialStoresItsTextureGuid() {
        val saved = save()

        listOf(material, sky, spark).forEach { assertTrue(saved.contains("\"${guid(it)}\""), "${it.name}: $saved") }
        assertFalse(listOf("Brick.skmat", "sky.hdr", "spark.png").any(saved::contains), "no paths saved: $saved")
        val text = material.readText()
        assertTrue(text.contains("\"${guid(brick)}\""), text)
        assertFalse(text.contains("brick.png"), text)
    }

    @Test
    fun RenamedMaterialAndTextures_ReopenedScene_FindsThemAtTheirNewPaths() {
        save()
        val registry = AssetRegistry(project).also { it.scan() }
        val movedMaterial = File(material.parentFile, "Walls/RedBrick.skmat").apply { parentFile.mkdirs() }
        val movedBrick = File(brick.parentFile, "red-brick.png")
        val movedSky = File(sky.parentFile, "Skies/dusk.hdr").apply { parentFile.mkdirs() }
        val movedSpark = File(spark.parentFile, "ember.png")
        assertTrue(registry.move(material, movedMaterial))
        assertTrue(registry.move(brick, movedBrick))
        assertTrue(registry.move(sky, movedSky))
        assertTrue(registry.move(spark, movedSpark))

        val reopened = reopen()
        val wall = reopened.wall()

        assertEquals(movedMaterial.normalized(), wall.materialPath?.normalized())
        assertEquals(movedSky.normalized(), reopened.skyPath()?.normalized())
        assertEquals(movedSpark.normalized(), reopened.sparks().texturePath.normalized())
        val loader = AssetPaths().apply { projectRoot = project }
        assertNull(wall.resolveMaterialAsset(loader::readText) { Texture(filePath = loader.localPath(it)) })
        assertEquals(movedBrick.normalized(), wall.material?.baseColorTexture?.filePath?.normalized())
    }

    @Test
    fun ResavedMaterial_KeepsTheTextureGuid() {
        saveMaterial()
        val before = material.readText()
        val loaded = MaterialAsset.load(material).toMaterial { Texture(filePath = paths.localPath(it)) }

        MaterialAsset.from(loaded, "Brick", project).save(material)

        assertEquals(before, material.readText())
    }

    @Test
    fun ExportedGame_ResolvesTheMaterialAndItsTextureGuid_ThroughThePacksTable() {
        save()
        val projectFile = File(project, "Game.skateproject").apply { writeText("{}") }
        val game = Project(
            name = "Game", projectPath = projectFile.absolutePath,
            defaultScene = sceneFile.absolutePath, scenesPath = listOf(sceneFile.absolutePath),
        )
        val out = File(dir, "out")
        assertTrue(AssetsPacker(LoggerService(), gameStringsDir = File(dir, "no-strings")).pack(game, outputDir = out))
        val textureGuid = guid(brick)
        project.renameTo(File(dir, "Hidden"))

        val bin = File(out, AssetsPacker.BIN_FILE).readBytes()
        val headerSize = ByteBuffer.wrap(bin.copyOfRange(0, Int.SIZE_BYTES)).int + Int.SIZE_BYTES
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(Int.SIZE_BYTES, headerSize).toString(Charsets.UTF_8))
        val packed = AssetPaths().apply {
            pack = AssetsResolver(Serializer(), LoggerService()).apply { initialize(atlas, bin, headerSize) }
            engineDefaults = EngineDefaultResolver(File(dir, "no-engine"))
        }
        val text = packed.readText("Scenes/Yard.scene") ?: error("scene not packed: ${atlas.values.flatten()}")
        val yard = Serializer(packed).decodeFile<Scene>(FileKind.SCENE, text)

        assertEquals("Assets/Materials/Brick.skmat", yard.wall().materialPath)
        assertEquals("Assets/Textures/sky.hdr", yard.skyPath())
        assertEquals("Assets/Textures/spark.png", yard.sparks().texturePath)
        assertNotNull(packed.readText("Assets/Materials/Brick.skmat"), "the material named only by GUID is packed")
        assertEquals("Assets/Textures/brick.png", packed.resolveReference(textureGuid))
        assertNotNull(packed.readBytes(textureGuid), "the texture named only inside the material is packed")
    }
}
