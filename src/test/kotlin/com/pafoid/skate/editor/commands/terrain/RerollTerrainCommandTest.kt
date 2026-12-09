package com.pafoid.skate.editor.commands.terrain

import com.pafoid.skate.editor.events.TerrainAction
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.terrain.TerrainBrush
import com.pafoid.skate.editor.terrain.TerrainEditRecorder
import com.pafoid.skate.editor.terrain.TerrainTool
import com.pafoid.skate.editor.ui.handlers.TerrainActionHandler
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.terrain.TerrainAssetStore
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.terrain.TerrainPreset
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** EDT-95 (REN-28 §5.1): rerolling a terrain with edits, keeping or discarding them, with undo. */
class RerollTerrainCommandTest {
    @TempDir
    lateinit var dir: File

    private val invalidated = mutableListOf<String>()

    /** A terrain with an asset holding one sculpted chunk record. */
    private fun sculptedTerrain(): Pair<TerrainComponent, File> {
        val t = TerrainComponent(sizeMetres = 32f, sampleSpacing = 1f, chunkQuads = 8, heightScaleMetres = 10f,
            recipe = TerrainPreset.ROLLING_HILLS.recipe(), streaming = TerrainStreaming.OFF, seedName = "terrain/reroll-test")
        GameObject("Ground").addComponent(Transform()).addComponent(t)
        assertTrue(t.runtime.ensureBuilt(t.key(2L), parallel = false))
        val folder = TerrainAssetStore.create(dir, "Ground", t)
        TerrainBrush.sculpt(t.runtime, TerrainTool.RAISE, 4f, 4f, 2f, 5f, 0.5f, 0f, TerrainEditRecorder())
        t.runtime.markEdited()
        TerrainAssetStore(folder).save(t)
        assertTrue(t.runtime.hasEdits)
        return t to folder
    }

    private fun regions(folder: File) = TerrainAssetStore(folder).regionsDir.listFiles().orEmpty().associate { it.name to it.readBytes() }

    @Test
    fun Discard_RemovesTheRecordsAndTheEdits_WithTheNewSeedInTheAsset_AndUndoBringsThemBack() {
        val (t, folder) = sculptedTerrain()
        val before = regions(folder)
        assertTrue(before.isNotEmpty())
        val offset = t.seedOffset
        val command = RerollTerrainCommand(t, discardEdits = true, folder = folder, save = { error("not saved") }, invalidate = { invalidated += it })

        command.execute()
        assertEquals(offset + 1, t.seedOffset)
        assertTrue(regions(folder).isEmpty(), "no chunk records left")
        assertFalse(t.runtime.hasEdits)
        assertEquals(offset + 1, TerrainAssetStore(folder).loadDocument().seedOffset, "the asset rerolls too, or a rebuild applies the old seed")
        assertEquals(listOf(t.asset), invalidated)

        command.undo()
        assertEquals(offset, t.seedOffset)
        assertEquals(offset, TerrainAssetStore(folder).loadDocument().seedOffset)
        val after = regions(folder)
        assertEquals(before.keys, after.keys)
        before.forEach { (name, bytes) -> assertArrayEquals(bytes, after.getValue(name), name) }
        assertEquals(2, invalidated.size)
    }

    @Test
    fun Keep_SavesTheEditsWithTheNewSeed_AndUndoSavesTheOldOne() {
        val (t, folder) = sculptedTerrain()
        val saved = mutableListOf<Int>()
        val command = RerollTerrainCommand(t, discardEdits = false, folder = folder, save = { saved += it.seedOffset }, invalidate = { invalidated += it })
        val offset = t.seedOffset

        command.execute()
        assertEquals(listOf(offset + 1), saved, "saved after the reroll: unsaved edits survive the rebuild")
        assertTrue(t.runtime.hasEdits)
        assertTrue(regions(folder).isNotEmpty())
        command.undo()
        assertEquals(listOf(offset + 1, offset), saved)
        assertTrue(invalidated.isEmpty())
    }

    @Test
    fun Discard_WithoutAnAsset_DropsTheInMemoryEdits() {
        val (t, _) = sculptedTerrain()
        val command = RerollTerrainCommand(t, discardEdits = true, folder = null, save = {}, invalidate = { invalidated += it })
        command.execute()
        assertFalse(t.runtime.hasEdits)
        command.undo()
        assertTrue(invalidated.isEmpty())
    }

    @Test
    fun TheWarningsChoices_AreOneUndoStepEach() {
        val events = EventSystem()
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        val undo = UndoRedoManager(events, logger)
        TerrainActionHandler(events, undo, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), logger)
        val t = TerrainComponent()
        val offset = t.seedOffset

        events.publish(TerrainAction.Reroll(t, discardEdits = false))
        assertEquals(offset + 1, t.seedOffset)
        events.publish(TerrainAction.Reroll(t, discardEdits = true))
        assertEquals(offset + 2, t.seedOffset)
        assertTrue(undo.undo())
        assertTrue(undo.undo())
        assertEquals(offset, t.seedOffset)
    }
}
