package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.commands.CommandNames
import com.pafoid.skate.editor.commands.project.SaveModelImportSettingsCommand
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.meta.ModelCollision
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.assets.meta.ModelUpAxis
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.pack.PackedImportSettings
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** AST-46: the model section of the Properties window, from Apply to the model on screen. */
class ModelImportPanelTest {
    @TempDir
    lateinit var dir: File

    private val previous = RhiContext.device

    @BeforeEach
    fun setUp() { RhiContext.device = FakeRhiDevice() }

    @AfterEach
    fun tearDown() { RhiContext.device = previous }

    private val zUpCentimetres = ModelImportSettings(scale = 0.01f, upAxis = ModelUpAxis.Z_UP, collision = ModelCollision.BOX)

    /** A triangle 100 units wide along X and 200 along Z (height, when Z is up). */
    private fun projectModel(): File {
        val project = File(dir, "Game").also { ProjectLayout.create(it) }
        return File(ProjectLayout.assetsDir(project), "Models/tri.obj").apply {
            parentFile.mkdirs()
            writeText("v 0 0 0\nv 100 0 0\nv 0 0 200\nvn 0 1 0\nf 1//1 2//1 3//1\n")
        }
    }

    private fun maxCoord(assets: AssetsManager, obj: File, axis: Int): Float =
        assets.getModel(obj.absolutePath)!!.mesh.flatMap { it.vertices.toList().chunked(3) }.maxOf { it[axis] }

    @Test
    fun Apply_SavesTheSidecarAndTheLoadedModelIsRebuilt_UndoAndRedoPutThemBackAndForth() {
        val obj = projectModel()
        val registry = AssetRegistry(obj.parentFile.parentFile.parentFile)
        val assets = AssetsManager(Serializer(), LoggerService())
        val model = assets.loadModel(obj.absolutePath)
        assertEquals(200f, maxCoord(assets, obj, 2), 1e-3f)
        val history = UndoRedoManager(EventSystem(), LoggerService())
        val panel = ModelImportPanel(mockk(relaxed = true), history::executeCommand) { file, value ->
            SaveModelImportSettingsCommand(file, value, registry, assets::reimportModel)
        }

        panel.editing.show(obj, ModelImportSettings.read(obj))
        panel.editing.value = zUpCentimetres
        assertTrue(panel.apply(obj))

        assertEquals(zUpCentimetres, ModelImportSettings.read(obj))
        val guid = AssetMeta.read(obj)!!.guid
        assertSame(model, assets.getModel(obj.absolutePath), "the same object: every user sees the change")
        assertEquals(zUpCentimetres, model.importSettings)
        // Z up -> Y up: the 200 along Z becomes 2 along Y, the 100 along X becomes 1.
        assertEquals(2f, maxCoord(assets, obj, 1), 1e-3f)
        assertEquals(1f, maxCoord(assets, obj, 0), 1e-3f)
        assertFalse(panel.editing.dirty)
        assertEquals("command.SaveModelImportSettingsCommand", CommandNames.key(history.getUndoHistory().single()))

        history.undo()
        assertEquals(ModelImportSettings(), ModelImportSettings.read(obj))
        assertEquals(guid, AssetMeta.read(obj)!!.guid)
        assertEquals(200f, maxCoord(assets, obj, 2), 1e-3f)

        history.redo()
        assertEquals(2f, maxCoord(assets, obj, 1), 1e-3f)
    }

    @Test
    fun Apply_WithoutAProjectSavesNothingAndKeepsNoHistory() {
        val obj = projectModel()
        val history = UndoRedoManager(EventSystem(), LoggerService())
        val panel = ModelImportPanel(mockk(relaxed = true), history::executeCommand) { file, value ->
            SaveModelImportSettingsCommand(file, value, null) { true }
        }
        panel.editing.show(obj, ModelImportSettings())
        panel.editing.value = zUpCentimetres

        assertFalse(panel.apply(obj))
        assertEquals(0, history.getUndoCount())
        assertTrue(panel.editing.dirty)
        assertNull(AssetMeta.read(obj))
    }

    @Test
    fun Settings_FallBackToDefaultsForBadValuesAndRoundTripThroughTheSidecar() {
        assertEquals(ModelImportSettings(), ModelImportSettings.from(mapOf(ModelImportSettings.SCALE to "-2", ModelImportSettings.UP_AXIS to "sideways")))
        assertEquals(zUpCentimetres, ModelImportSettings.from(zUpCentimetres.toSettings()))
        assertEquals(ModelImportSettings(), ModelImportSettings.forPath("*packed"))
    }

    @Test
    fun Reimport_OfAModelNotLoadedDoesNothing() {
        assertFalse(AssetsManager(Serializer(), LoggerService()).reimportModel(File(dir, "never-loaded.obj")))
    }

    @Test
    fun Pack_KeepsNonDefaultModelSettingsOnly() {
        val obj = projectModel()
        assertNull(PackedImportSettings.input(obj, "Models/tri.obj"))
        val registry = AssetRegistry(obj.parentFile.parentFile.parentFile)
        registry.register(obj)
        File(AssetMeta.sidecarOf(obj).path).writeText(AssetMeta.encode(zUpCentimetres.applyTo(AssetMeta.read(obj)!!)))
        assertNotNull(PackedImportSettings.input(obj, "Models/tri.obj"))
    }
}
