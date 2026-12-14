package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.commands.objects.EditMaterialCommand
import com.pafoid.skate.editor.commands.objects.MaterialState
import com.pafoid.skate.editor.imgui.components.InspectorEditTracker
import com.pafoid.skate.editor.imgui.components.surfaceNameKey
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.loading.FakeAssetCodec
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.render.material.DEFAULT_MATERIAL_SURFACE
import com.pafoid.skate.engine.render.material.MaterialAsset
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.Properties

class SurfacePickerTest {
    @TempDir
    lateinit var project: File

    @Test
    fun materialFile_SurfacePick_IsSavedByApply_AndUndoRestoresTheFile() {
        val paths = AssetPaths().apply { projectRoot = project }
        val assets = AssetsManager(Serializer(paths), mockk<LoggerService>(relaxed = true), FakeAssetCodec())
        val engine = mockk<Engine>(relaxed = true).also {
            every { it.assetsManager } returns assets
            every { it.sceneManager.openScenes } returns mutableListOf()
        }
        val file = File(project, "Assets/Materials/Ground.skmat").apply {
            parentFile.mkdirs()
            writeText(MaterialAsset.from(Material(), "Ground").toJson())
        }
        val original = file.readText()
        val undo = com.pafoid.skate.editor.systems.UndoRedoManager(com.pafoid.skate.engine.core.EventSystem(), com.pafoid.skate.engine.core.LoggerService())
        val inspector = MaterialFileInspector(engine, com.pafoid.skate.editor.operations.EditorSession(engine, mockk(relaxed = true), undo))

        inspector.refresh(file)
        assertEquals(DEFAULT_MATERIAL_SURFACE, inspector.draft.state.surface, "a material without the field reads as concrete")
        inspector.draft.edit(inspector.draft.state.copy(surface = "sand"))
        assertTrue(inspector.draft.dirty)
        assertTrue(inspector.apply(file))

        assertEquals("sand", MaterialAsset.load(file).surface)
        assertTrue(undo.undo(), "one undoable edit")
        assertEquals(original, file.readText())
        assertEquals(DEFAULT_MATERIAL_SURFACE, MaterialAsset.load(file).surface)
    }

    @Test
    fun objectMaterial_SurfacePick_IsOneUndoableEdit() {
        val material = Material()
        val before = MaterialState.of(material)
        assertEquals(DEFAULT_MATERIAL_SURFACE, before.surface)

        val command = EditMaterialCommand(material, before, before.copy(surface = "ice"))
        command.execute()
        assertEquals("ice", material.surface)
        assertEquals("ice", MaterialState.of(material).surface)
        command.undo()
        assertEquals(DEFAULT_MATERIAL_SURFACE, material.surface)
        assertEquals("ice", MaterialState.of(material.also { command.execute() }).surface, "redo")
    }

    @Test
    fun terrainLayer_SurfacePick_IsOneUndoableEdit() {
        var clock = 0L
        val tracker = InspectorEditTracker { clock }
        val terrain = TerrainComponent()
        val layers = terrain.layers.toList()

        tracker.track(terrain) { terrain.layers[0] = terrain.layers[0].copy(surface = "snow") }
        val edit = tracker.settle(anyItemActive = false).single()
        assertEquals(setOf("layers"), edit.changes.keys.map { it.name }.toSet())

        val command = EditComponentFieldsCommand(terrain, edit.changes)
        command.undo()
        assertEquals(layers, terrain.layers)
        command.execute()
        assertEquals("snow", terrain.layers[0].surface)
        assertEquals(SurfaceTypes["snow"], terrain.layers[0].surfaceType(0))
    }

    @Test
    fun everySurface_AndThePickers_HaveEnglishAndFrenchText() {
        for (lang in listOf("", "_fr")) {
            val props = Properties()
            for (area in listOf("components", "core")) {
                SurfacePickerTest::class.java.getResourceAsStream("/editor/strings/$area$lang.properties")!!.reader(Charsets.UTF_8).use(props::load)
            }
            val keys = SurfaceTypes.ALL.map { surfaceNameKey(it.id) } + listOf("material.surface", "material.surface.tooltip")
            keys.forEach { assertTrue(!props.getProperty(it).isNullOrBlank(), "$lang: $it") }
        }
    }
}
