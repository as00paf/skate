package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.loading.FakeAssetCodec
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.render.material.MaterialAsset
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.templates.showcase.FeatureShowcase
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.Properties

class MaterialFileInspectorTest {
    @TempDir
    lateinit var project: File

    private val paths by lazy { AssetPaths().apply { projectRoot = project } }
    private val assets by lazy { AssetsManager(Serializer(paths), mockk<LoggerService>(relaxed = true), FakeAssetCodec()) }

    private fun showcase(): Scene {
        val prefabAssets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } returns `3dModel`(mesh = listOf())
            every { it.getTexture(any()) } returns Texture()
        }
        val prefabEngine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns prefabAssets }
        val prefabs = PrefabsGenerator(prefabEngine).apply { projectAssetsDir = File(project, "Assets").path + File.separator }
        File(project, "Assets").mkdirs()
        return FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)
    }

    private fun sphere(scene: Scene) =
        scene.findFirstByName("[Materials] Asset").orFail().requireComponent<RenderComponent>()

    @Test
    fun ShowcaseMaterialFile_EditAndApply_SavesTheFileAndRecoloursTheSphere_UndoRestoresBoth() {
        val scene = showcase()
        val engine = mockk<Engine>(relaxed = true).also {
            every { it.assetsManager } returns assets
            every { it.sceneManager.openScenes } returns mutableListOf(scene)
        }
        val file = File(sphere(scene).materialPath.orFail())
        assertTrue(file.isFile, "the showcase writes its .skmat into the project")
        val original = file.readText()
        val rock = "Assets/Textures/rock.png".also { File(project, it).apply { parentFile.mkdirs(); writeBytes(ByteArray(4)) } }
        val undo = UndoRedoManager(EventSystem(), LoggerService())
        val inspector = MaterialFileInspector(engine, EditorSession(engine, mockk(relaxed = true), undo))

        assertTrue(inspector.handles(file))
        assertFalse(inspector.handles(File(project, rock)))
        inspector.refresh(file)
        assertEquals(FeatureShowcase.ASSET_MATERIAL_NAME, inspector.draft.name)
        val before = Vector4f(sphere(scene).material.orFail().baseColor)

        val red = Vector4f(0.9f, 0.1f, 0.1f, 1f)
        inspector.draft.name = "Ruby"
        inspector.draft.edit(inspector.draft.state.copy(baseColor = red, metallic = 0.8f, alphaMode = AlphaMode.MASK,
            alphaCutoff = 0.3f, doubleSided = true, baseColorTexture = assets.getTexture(rock)))
        assertTrue(inspector.draft.dirty)
        assertTrue(inspector.apply(file))
        assertFalse(inspector.draft.dirty)

        val saved = MaterialAsset.load(file)
        assertEquals("Ruby", saved.name)
        assertEquals(listOf(0.9f, 0.1f, 0.1f, 1f), saved.params["baseColor"])
        assertEquals(listOf(0.8f), saved.params["metallicFactor"])
        assertEquals(AlphaMode.MASK, saved.alphaMode)
        assertEquals(0.3f, saved.alphaCutoff)
        assertTrue(saved.doubleSided)
        assertEquals(guid(File(project, rock)), saved.textures["baseColor"], "the texture is saved as its GUID")
        val material = sphere(scene).material.orFail()
        assertEquals(red, material.baseColor, "the linked sphere shows the change")
        assertEquals(0.8f, material.metallicFactor)
        assertTrue(material.baseColorTexture.orFail().filePath.orFail().endsWith("rock.png"))

        assertTrue(undo.undo(), "one undoable edit")
        assertEquals(original, file.readText())
        assertEquals(before, sphere(scene).material.orFail().baseColor)
        assertNotEquals(red, sphere(scene).material.orFail().baseColor)
    }

    private fun session(engine: Engine) =
        EditorSession(engine, mockk(relaxed = true), mockk<UndoRedoManager>(relaxed = true))

    private fun guid(file: File): String = requireNotNull(AssetMeta.read(file)) { "no sidecar for $file" }.guid.value

    @Test
    fun AppliedTexture_RenamedAfterwards_IsStillFoundByTheMaterial() {
        val file = File(project, "Assets/Materials/Wall.skmat").apply { parentFile.mkdirs() }
        MaterialAsset(name = "Wall").save(file)
        val brick = File(project, "Assets/Textures/brick.png").apply { parentFile.mkdirs(); writeBytes(ByteArray(4)) }
        val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets }
        val undo = UndoRedoManager(EventSystem(), LoggerService())
        val inspector = MaterialFileInspector(engine, EditorSession(engine, mockk(relaxed = true), undo))
        inspector.refresh(file)
        inspector.draft.edit(inspector.draft.state.copy(baseColorTexture = assets.getTexture(brick.absolutePath)))
        assertTrue(inspector.apply(file))

        val renamed = File(brick.parentFile, "red-brick.png")
        assertTrue(AssetRegistry(project).also { it.scan() }.move(brick, renamed))

        val reopened = AssetPaths().apply { projectRoot = project }
        val material = MaterialAsset.load(file).toMaterial { Texture(filePath = reopened.localPath(it)) }
        assertEquals(renamed.canonicalPath, material.baseColorTexture?.filePath?.let { File(it).canonicalPath })
    }

    @Test
    fun ChangedOnDisk_ReloadsWhileClean_KeepsUnappliedEdits() {
        val file = File(project, "Assets/Materials/Gold.skmat").apply { parentFile.mkdirs() }
        MaterialAsset(name = "Gold").save(file)
        val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets }
        val inspector = MaterialFileInspector(engine, session(engine))
        inspector.refresh(file)
        MaterialAsset(name = "Brass").save(file)
        file.setLastModified(file.lastModified() + 2000)
        inspector.refresh(file)
        assertEquals("Brass", inspector.draft.name)

        inspector.draft.name = "Mine"
        MaterialAsset(name = "Copper").save(file)
        file.setLastModified(file.lastModified() + 4000)
        inspector.refresh(file)
        assertEquals("Mine", inspector.draft.name, "unapplied edits are not overwritten")
        inspector.draft.revert()
        assertEquals("Brass", inspector.draft.name)
    }

    @Test
    fun UnreadableFile_ShowsAnError_AndCannotBeApplied() {
        val file = File(project, "Broken.skmat").apply { writeText("{ not json") }
        val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets }
        val inspector = MaterialFileInspector(engine, session(engine))
        inspector.refresh(file)
        assertNotNull(inspector.draft.error)
        assertFalse(inspector.draft.dirty)
    }

    @Test
    fun EveryRow_HasAnEnglishAndFrenchTooltip() {
        val keys = listOf("baseColor", "baseColorFactor", "metallicFactor", "roughnessFactor", "emissiveFactor", "alphaMode",
            "alphaCutoff", "doubleSided", "shader", "baseColorTexture", "normalTexture", "metallicRoughnessTexture",
            "aoTexture", "emissiveTexture", "file.name").flatMap { listOf("material.$it", "material.$it.tooltip") } +
            listOf("material.file.hint", "material.file.invalid")
        for (file in listOf("render.properties", "render_fr.properties")) {
            val props = Properties().apply {
                MaterialFileInspectorTest::class.java.getResourceAsStream("/editor/strings/$file")
                    .orFail().reader(Charsets.UTF_8).use(::load)
            }
            keys.forEach { assertTrue(!props.getProperty(it).isNullOrBlank(), "$file: $it") }
        }
    }
}
