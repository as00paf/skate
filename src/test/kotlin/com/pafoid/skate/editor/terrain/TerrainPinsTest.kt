package com.pafoid.skate.editor.terrain

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.terrain.TerrainDocument
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.streaming.ChunkStreamingPlanner
import com.pafoid.skate.engine.terrain.streaming.Focus
import com.pafoid.skate.engine.terrain.streaming.StreamingRings
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.test.assertNotNull

class TerrainPinsTest {
    private fun terrain(streamed: Boolean = false): TerrainComponent {
        val t = TerrainComponent(sizeMetres = 32f, sampleSpacing = 1f, chunkQuads = 8, heightScaleMetres = 10f,
            recipe = TerrainPreset.ROLLING_HILLS.recipe(), streaming = TerrainStreaming.OFF, seedName = "terrain/pins-test")
        GameObject("Ground").addComponent(Transform()).addComponent(t)
        assertTrue(t.runtime.ensureBuilt(t.key(2L).copy(streamed = streamed), parallel = false))
        return t
    }

    private fun index(t: TerrainComponent, cx: Int, cz: Int) = cz * t.runtime.layout.orFail().chunksPerSide + cx

    @Test
    fun AStroke_PinsTheChunksItTouches_AsItTouchesThem() {
        val t = terrain()
        val recorder = TerrainEditRecorder()
        val changed = TerrainBrush.sculpt(t.runtime, TerrainTool.RAISE, 8f, 8f, 2f, 5f, 0.1f, 0f, recorder)
        assertTrue(changed > 0)
        TerrainPins.pin(t.runtime, recorder.before.keys)
        assertEquals(recorder.before.keys.map { (cx, cz) -> index(t, cx, cz) }.toSet(), t.runtime.pinned)
        assertTrue(t.runtime.pinned.size > 1, "a stroke over a corner touches its neighbours too")
    }

    @Test
    fun UndoAndRedoOfAStroke_PinTheChunksTheyWriteBack() {
        val t = terrain()
        val recorder = TerrainEditRecorder()
        TerrainBrush.sculpt(t.runtime, TerrainTool.RAISE, 4f, 4f, 2f, 5f, 0.1f, 0f, recorder)
        TerrainPins.unpin(t.runtime)

        TerrainBrush.restore(t.runtime, recorder.before)
        assertEquals(recorder.before.keys.map { (cx, cz) -> index(t, cx, cz) }.toSet(), t.runtime.pinned)
    }

    @Test
    fun ChunksOutsideTheTerrain_AreNotPinned() {
        val t = terrain()
        TerrainPins.pin(t.runtime, listOf(-1 to 0, 0 to 99, 1 to 1))
        assertEquals(setOf(index(t, 1, 1)), t.runtime.pinned)
    }

    @Test
    fun PinnedChunks_AreNeverEvicted_ByTheStreamingPlanner() {
        val t = terrain(streamed = true)
        val layout = t.runtime.layout.orFail()
        TerrainPins.pin(t.runtime, listOf(3 to 3))
        val planner = ChunkStreamingPlanner(layout)
        val resident = BooleanArray(layout.chunkCount) { true }
        val pinned = BooleanArray(layout.chunkCount) { it in t.runtime.pinned }
        // A focus at the far corner with tiny rings: every other resident chunk is evicted
        planner.plan(listOf(Focus().set(0f, 0f, 0f, 0f, true, 1f, 0)), 1, StreamingRings(physics = 1f, detail = 1f, far = 2f),
            resident, BooleanArray(layout.chunkCount), pinned)
        val evicted = (0 until planner.evictionCount).map { planner.evictions[it] }.toSet()
        assertTrue(evicted.isNotEmpty())
        assertFalse(index(t, 3, 3) in evicted, "the edited chunk stays")
    }

    @Test
    fun ASuccessfulSave_UnpinsEverything_AFailedOneKeepsThem() {
        val t = terrain().also { it.asset = "guid" }
        fun pinned() = TerrainPins.pin(t.runtime, listOf(0 to 0, 1 to 0))

        pinned()
        TerrainEditing({ null }, {}, { null }, saveAsset = { null }).save(t)
        assertEquals(2, t.runtime.pinned.size, "nothing written: still unsaved")

        TerrainEditing({ null }, {}, { null }, saveAsset = { error("disk full") }).save(t)
        assertEquals(2, t.runtime.pinned.size, "failed: still unsaved")

        TerrainEditing({ null }, {}, { null }, saveAsset = { Unit }).save(t)
        assertTrue(t.runtime.pinned.isEmpty())

        pinned()
        TerrainSettingsSave(
            stored = { null },
            save = { TerrainPins.unpin(it.runtime) },
        ).saveChanged(t.gameObject.orFail())
        assertTrue(t.runtime.pinned.isEmpty(), "saving the scene saves the changed asset")
    }

    @Test
    fun SavingTheScene_RetriesAStrokeWhoseAssetSaveFailed_Once() {
        val t = terrain().also { it.asset = "guid" }
        val document = TerrainDocument.of(t)
        var saves = 0
        val saver = TerrainSettingsSave(stored = { document }, save = { saves++; TerrainPins.unpin(it.runtime) })
        assertTrue(saver.saveChanged(assertNotNull(t.gameObject)).isEmpty(), "nothing edited")

        TerrainPins.pin(t.runtime, listOf(0 to 0))
        TerrainEditing({ null }, {}, { null }, saveAsset = { error("disk full") }).save(t)
        saver.saveChanged(assertNotNull(t.gameObject))
        saver.saveChanged(assertNotNull(t.gameObject))
        assertEquals(1, saves)
    }

    @Test
    fun TheNote_SaysWhenTheDetailRadiusIsReduced_AndHowMuchIsPinned() {
        val t = terrain(streamed = true)
        val rings = StreamingRings(physics = 16f, detail = 512f)
        assertNull(TerrainPins.note(t.runtime, rings, budgetBytes = 1L shl 40, bytesPerChunk = 1000), "fits, nothing pinned")

        val reduced = TerrainPins.note(t.runtime, rings, budgetBytes = 100_000, bytesPerChunk = 1000).orFail()
        assertTrue(reduced.detailReduced)
        assertTrue(reduced.fittedDetail < 512f)
        assertFalse(reduced.suggestSave)

        TerrainPins.pin(t.runtime, listOf(0 to 0, 1 to 1))
        val pinned = TerrainPins.note(t.runtime, rings, budgetBytes = 1L shl 40, bytesPerChunk = 1000).orFail()
        assertFalse(pinned.detailReduced)
        assertTrue(pinned.suggestSave)
        assertEquals(2, pinned.pinnedChunks)
        assertEquals(2000L, pinned.pinnedBytes)

        assertNull(TerrainPins.note(terrain(streamed = false).runtime, rings, 100_000, 1000), "all chunks resident: no note")
    }
}
