package com.pafoid.skate.editor.terrain

import com.pafoid.skate.editor.commands.terrain.ClearTrailsCommand
import com.pafoid.skate.editor.events.TerrainAction
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.TerrainActionHandler
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.terrain.surface.TrailStampKind
import com.pafoid.skate.engine.terrain.surface.TrailStore
import com.pafoid.skate.engine.terrain.surface.TrailSurfaceLookup
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Properties

/** EDT-150: the deformation overlay and Clear Trails (undoable) on a terrain's TrailStore (REN-61). */
class TrailsEditorTest {
    private val sand = TrailSurfaceLookup { _, _ -> SurfaceTypes["sand"] }

    @AfterEach
    fun reset() { TrailOverlay.enabled = false }

    /** A wheel rut along X at z = [z], from x = 1 to [length] (terrain-local metres). */
    private fun TrailStore.rut(z: Float, length: Float = 3f) =
        assertTrue(stamp(1f, z, length, z, 0.1f, 1f, TrailStampKind.WHEEL, 0f, sand))

    private fun depths(store: TrailStore) = listOf(1.5f to 2f, 2.5f to 2f, 30.5f to 30f).map { (x, z) -> store.depthAt(x, z) }

    @Test
    fun clearTrails_EmptiesTheStore_AndUndoBringsThemBack() {
        val terrain = TerrainComponent()
        val store = terrain.runtime.trails
        store.rut(2f); store.rut(30f, 31f)
        val tiles = store.tileCount
        val before = depths(store)
        assertTrue(before.all { it > 0f })

        val command = ClearTrailsCommand(terrain)
        assertFalse(command.isNoOp)
        command.execute()
        assertEquals(0, store.tileCount)
        assertEquals(listOf(0f, 0f, 0f), depths(store))

        command.undo()
        assertEquals(tiles, store.tileCount)
        assertEquals(before, depths(store))
        assertEquals(SurfaceTypes["sand"], store.surfaceAt(1.5f, 2f))

        command.execute()
        assertEquals(0, store.tileCount, "redo")
    }

    @Test
    fun clearTrails_FromTheInspector_IsOneUndoStep_AndNothingWhenThereAreNoTrails() {
        val events = EventSystem()
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        val undo = UndoRedoManager(events, logger)
        TerrainActionHandler(events, undo, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), logger)
        val terrain = TerrainComponent()
        val store = terrain.runtime.trails

        events.publish(TerrainAction.ClearTrails(terrain))
        assertFalse(undo.undo(), "no trails: nothing on the undo stack")

        store.rut(2f)
        val depth = store.depthAt(1.5f, 2f)
        events.publish(TerrainAction.ClearTrails(terrain))
        assertEquals(0, store.tileCount)
        assertTrue(undo.undo())
        assertEquals(depth, store.depthAt(1.5f, 2f))
        undo.redo()
        assertEquals(0, store.tileCount)
    }

    private class Line(val from: Vector3f, val to: Vector3f, val color: Vector3f)

    private fun draw(store: TrailStore, origin: Vector3f = Vector3f(), camera: Vector3f = Vector3f(), height: Float = 0f): Pair<Int, List<Line>> {
        val lines = ArrayList<Line>()
        val tiles = TrailOverlay.draw(store, origin, { _, _ -> height }, camera) { a, b, c -> lines += Line(Vector3f(a), Vector3f(b), Vector3f(c)) }
        return tiles to lines
    }

    @Test
    fun overlay_IsOffByDefault_AndToggles() {
        assertFalse(TrailOverlay.enabled)
        TrailOverlay.enabled = true
        assertTrue(TrailOverlay.enabled)
        TrailOverlay.enabled = false
        assertFalse(TrailOverlay.enabled)
    }

    @Test
    fun overlay_OutlinesEachTile_AndTicksTheTrail_ScaledByDepth_OnTheGround() {
        val store = TrailStore()
        assertEquals(0 to emptyList<Line>().size, draw(store).let { it.first to it.second.size }, "no trails: nothing drawn")

        store.rut(2f)
        val origin = Vector3f(100f, 5f, -50f)
        val (tiles, lines) = draw(store, origin, camera = Vector3f(102f, 0f, -48f), height = 1f)
        assertEquals(1, tiles)
        val outline = lines.filter { it.color == TrailOverlay.OUTLINE_COLOR }
        val ticks = lines.filter { it.color != TrailOverlay.OUTLINE_COLOR }
        assertEquals(16, outline.size, "four segments per edge")
        assertTrue(outline.all { it.from.x in 100f..104f && it.from.z in -50f..-46f && it.from.y > 6f }, "on the ground at the terrain's place")
        assertTrue(ticks.isNotEmpty())
        val sinkDepth = SurfaceTypes["sand"].sinkDepth
        for (t in ticks) {
            assertEquals(t.from.x, t.to.x); assertEquals(t.from.z, t.to.z)
            val height = t.to.y - t.from.y
            assertTrue(height > 0f && height <= sinkDepth * TrailOverlay.EXAGGERATION + 1e-4f)
            assertEquals(2f, t.from.z + 50f, TrailOverlay.BLOCK * TrailStore.TEXEL, "along the rut")
        }
        // The rut's centre line is about as deep as sand sinks (the nearest texel centre is a little off the line)
        assertEquals(sinkDepth * TrailOverlay.EXAGGERATION, ticks.maxOf { it.to.y - it.from.y }, sinkDepth * TrailOverlay.EXAGGERATION * 0.15f)
    }

    @Test
    fun overlay_ColoursShallowYellow_AndDeepRed() {
        assertTrue(TrailOverlay.SHALLOW_COLOR.equals(TrailOverlay.colorOf(0f), 1e-5f))
        assertTrue(TrailOverlay.DEEP_COLOR.equals(TrailOverlay.colorOf(TrailOverlay.DEEP), 1e-5f))
        assertTrue(TrailOverlay.DEEP_COLOR.equals(TrailOverlay.colorOf(TrailStore.MAX_DEPTH), 1e-5f))
        val half = TrailOverlay.colorOf(TrailOverlay.DEEP / 2)
        assertTrue(half.y < TrailOverlay.SHALLOW_COLOR.y && half.y > TrailOverlay.DEEP_COLOR.y)
    }

    @Test
    fun overlay_DrawsOnlyTheNearestTiles_AroundTheCamera() {
        val store = TrailStore()
        // A short rut in every tile of a 40 × 40 m grid (100 tiles), and one far line of 70 tiles along Z
        for (i in 0 until 10) for (k in 0 until 10) {
            val x = i * TrailStore.TILE_METRES + 1f
            assertTrue(store.stamp(x, k * TrailStore.TILE_METRES + 2f, x + 2f, k * TrailStore.TILE_METRES + 2f, 0.1f, 1f, TrailStampKind.WHEEL, 0f, sand))
        }
        for (k in 0 until 70) store.rut(k * TrailStore.TILE_METRES + 2f + 500f)
        assertEquals(170, store.tileCount)

        val (near, _) = draw(store, camera = Vector3f(2f, 0f, 2f))
        assertTrue(near in 1..TrailOverlay.MAX_TILES)
        val (far, lines) = draw(store, camera = Vector3f(2000f, 0f, 2000f))
        assertEquals(0, far, "nothing near a camera far away")
        assertTrue(lines.isEmpty())

        val (middle, middleLines) = draw(store, camera = Vector3f(20f, 0f, 20f))
        assertEquals(TrailOverlay.MAX_TILES, middle, "capped to the nearest")
        assertTrue(middleLines.all { it.from.z < 100f }, "the far line is not drawn")
        val (line, lineLines) = draw(store, camera = Vector3f(2f, 0f, 640f))
        assertEquals(32, line, "within ${TrailOverlay.RANGE} m (and a tile) along the line")
        assertTrue(lineLines.all { kotlin.math.abs(it.from.z - 640f) <= TrailOverlay.RANGE + 2 * TrailStore.TILE_METRES })
    }

    @Test
    fun theTrailControls_HaveEnglishAndFrenchText() {
        for (lang in listOf("", "_fr")) {
            val props = Properties()
            TrailsEditorTest::class.java.getResourceAsStream("/editor/strings/components$lang.properties")!!.reader(Charsets.UTF_8).use(props::load)
            for (key in listOf("showTrails", "trails.count", "clearTrails")) {
                for (k in listOf(key, "$key.tooltip")) {
                    assertFalse(props.getProperty("component.TerrainComponent.$k").isNullOrBlank(), "$lang: $k")
                }
            }
        }
    }
}
