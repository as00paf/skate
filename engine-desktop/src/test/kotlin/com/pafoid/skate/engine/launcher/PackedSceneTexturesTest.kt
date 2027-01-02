package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.pack.ByteArrayPackSource
import com.pafoid.skate.engine.assets.pack.PackBuilder
import com.pafoid.skate.engine.assets.pack.PackInput
import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.project.FileTypes
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.project.ProjectRuntime
import com.pafoid.skate.engine.render.material.MaterialAsset
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.scripting.api.ScriptRenderer
import com.pafoid.skate.engine.scripting.api.getComponent
import com.pafoid.skate.engine.scripting.runtime.ScriptEntityImpl
import com.pafoid.skate.engine.scripting.runtime.ScriptFacadeEnv
import com.pafoid.skate.engine.utils.AssetInfo
import com.pafoid.skate.engine.utils.Atlas
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO

class PackedSceneTexturesTest {
    private val engine = Engine()
    private val runtime = ProjectRuntime(engine, PostProcessConfig())
    private val logged = ArrayList<String>()
    private var previous: RhiDevice? = null
    private val device = FakeRhiDevice()
    private lateinit var source: CountingSource

    @BeforeEach
    fun fakeDevice() {
        previous = RhiContext.device
        RhiContext.device = device
        engine.logger.consoleSink = { line, _ -> logged += line }
    }

    @AfterEach
    fun restoreDevice() {
        runtime.reset()
        RhiContext.device = previous
    }

    @Test
    fun TexturedMaterialFile_OnARootObject_LoadsWithoutAskingForAnEmptyPath() {
        val render = RenderComponent(model = `3dModel`(MODEL), materialPath = MATERIAL)
        val scene = Scene("Start").apply { addChild(GameObject("Turntable").addComponent(render)) }

        open(scene)

        assertEquals(emptyList<String>(), logged.filter { "Could not resolve" in it })
        val material = current().children.single().getComponent<RenderComponent>()?.material
        assertNotNull(material?.baseColorTexture?.rhi)
        assertTrue(material?.baseColorTexture?.filePath.orEmpty().endsWith("rock.png"))
    }

    @Test
    fun ARootObject_LoadsItsModelAndTexturesOnce() {
        val render = RenderComponent(model = `3dModel`(MODEL), materialPath = MATERIAL)
        open(Scene("Start").apply { addChild(GameObject("Turntable").addComponent(render)) })

        assertEquals(1, engine.assetsManager.get3dModels().count { it.path.endsWith("table.obj") })
        assertEquals(1, engine.assetsManager.getTextures().count { it.filePath.orEmpty().endsWith("rock.png") })
    }

    @Test
    fun Restart_KeepsTheSkyTexture() {
        open(Scene("Start").apply { addComponent(EnvironmentComponent(skyTexture = Texture(filePath = SKY))) })
        assertNotNull(sky()?.rhi)

        assertTrue(GameSceneRestart(engine.sceneManager, engine.serializer, engine.eventSystem).restart())

        assertNotNull(sky()?.rhi)
    }

    @Test
    fun AModelAndMaterialSwappedInByAScript_AreReadFromThePack() {
        val plain = GameObject("Turntable").addComponent(RenderComponent())
        open(Scene("Start").apply { addChild(plain) })
        val entity = ScriptEntityImpl(current().children.single(), ScriptFacadeEnv(looks = engine.looks))
        val renderer = checkNotNull(entity.getComponent<ScriptRenderer>())

        renderer.setModel(MODEL)
        renderer.setMaterial(MATERIAL)
        val end = System.nanoTime() + 20_000_000_000L
        while (renderer.loading && System.nanoTime() < end) {
            engine.looks.update()
            Thread.sleep(1)
        }

        assertEquals(emptyList<String>(), logged.filter { "cannot be used" in it || "Failed" in it })
        assertEquals(MODEL to MATERIAL, renderer.model to renderer.material)
        val shown = current().children.single().getComponent<RenderComponent>()
        assertEquals(1, shown?.model?.mesh?.size)
        assertSame(shown?.model, engine.assetsManager.loadedModel(MODEL), "the next swap to it needs no worker")
        assertNotNull(shown?.material?.baseColorTexture?.rhi)
    }

    @Test
    fun APrefabLoadedAhead_SpawnsWithoutReadingThePackOrUploading() {
        open(Scene("Start"))
        val preload = engine.preloads.preload(listOf(PREFAB))
        val end = System.nanoTime() + 20_000_000_000L
        while (!preload.isReady && System.nanoTime() < end) {
            engine.preloads.update()
            Thread.sleep(1)
        }
        val before = Triple(source.reads, device.textures.size, device.inputs.size)

        val render = engine.scriptSpawner.prefab(PREFAB)?.getComponent<RenderComponent>()

        assertTrue(preload.isReady)
        assertEquals(emptyList<String>(), preload.failures)
        assertEquals(before, Triple(source.reads, device.textures.size, device.inputs.size))
        assertEquals(1, render?.model?.mesh?.size)
        assertNotNull(render?.material?.baseColorTexture?.rhi)
    }

    private fun current(): Scene = checkNotNull(engine.sceneManager.currentScene)

    private fun sky(): Texture? = current().getComponent<EnvironmentComponent>()?.skyTexture

    private fun open(scene: Scene) {
        val files = mapOf(
            SCENE to engine.serializer.encodeFile(FileKind.SCENE, scene).toByteArray(),
            MATERIAL to MaterialAsset(name = "Rock", textures = mapOf("baseColor" to TEXTURE)).toJson().toByteArray(),
            MODEL to "v 0 0 0\nv 1 0 0\nv 0 1 0\nvn 0 0 1\nvt 0 0\nf 1/1/1 2/1/1 3/1/1\n".toByteArray(),
            TEXTURE to png(0xFF808080.toInt()),
            SKY to png(0xFF4060FF.toInt()),
            PREFAB to prefab(),
        )
        val inputs = files.map { (path, bytes) -> PackInput(path, path, typeOf(path).name, bytes) }
        val pack = PackBuilder.build("Game", inputs)
        val atlas = Atlas()
        pack.manifest.entries.groupBy { it.path.substringAfterLast('.') }.forEach { (extension, entries) ->
            atlas[extension] = entries.map {
                AssetInfo(typeOf(it.path), it.path, it.position, it.storedSize, it.rawSize, it.compressed, it.sha256)
            }
        }
        val project = Project(
            name = "PackedSceneTextures",
            projectPath = "Game.skateproject",
            defaultScene = SCENE,
            scenesPath = emptyList(),
        )
        source = CountingSource(ByteArrayPackSource(pack.data))
        assertTrue(runtime.openPacked(project, source, atlas, 0))
    }

    private fun prefab(): ByteArray {
        val go = GameObject("Rock").addComponent(RenderComponent(model = `3dModel`(MODEL), materialPath = MATERIAL))
        val file = File.createTempFile("rock", ".prefab")
        return try {
            PrefabStore(engine.serializer)
                .save(PrefabService(engine.serializer).createAsset("rock", go), file).toByteArray()
        } finally {
            file.delete()
        }
    }

    private class CountingSource(private val pack: PackSource) : PackSource by pack {
        var reads = 0
            private set

        @Synchronized
        override fun read(position: Long, length: Int): ByteArray = pack.read(position, length).also { reads++ }
    }

    private fun typeOf(path: String) = FileTypes.resolve(File(path))

    private fun png(rgb: Int): ByteArray {
        val image = BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until 4) for (x in 0 until 4) image.setRGB(x, y, rgb)
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    private companion object {
        const val PREFAB = "Assets/Prefabs/rock.prefab"
        const val SCENE = "Scenes/Start.scene"
        const val MATERIAL = "Assets/Materials/turntable.skmat"
        const val MODEL = "Assets/Models/table.obj"
        const val TEXTURE = "Assets/Textures/rock.png"
        const val SKY = "Assets/Textures/sky.png"
    }
}
