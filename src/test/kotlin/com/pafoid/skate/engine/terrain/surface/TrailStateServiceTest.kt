package com.pafoid.skate.engine.terrain.surface

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.save.GameSaves
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.assets.save.SaveGameStore
import com.pafoid.skate.engine.assets.save.SaveSections
import com.pafoid.skate.engine.assets.save.terrainId
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.LayerRule
import com.pafoid.skate.engine.terrain.TerrainPreset
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** REN-62 (REN-44 §4.2, §10, human Q2): the `SKTR` trail section of a save game. */
class TrailStateServiceTest {
    @TempDir
    lateinit var dir: File

    private val beach = TrailSurfaceLookup { lx, _ -> if (lx < 3f) SurfaceTypes.SAND else SurfaceTypes.SNOW }

    /** Wheel ruts across sand and snow over three tiles, footprints in the negative quadrant, partly faded. */
    private fun trodden() = TrailStore().apply {
        stamp(0.3f, 1f, 7.5f, 1.4f, 0.15f, 1f, TrailStampKind.WHEEL, 1f, beach)
        stamp(-2.2f, -3.1f, -2.2f, -3.1f, 0.12f, 0.6f, TrailStampKind.FOOT, 2f, beach)
        stamp(5.1f, -0.4f, 5.1f, -0.4f, 0.3f, 1f, TrailStampKind.BODY, 3f, beach)
        decay(40f, TrailDecay.SURFACE, 16)
    }

    private fun assertSameTrails(a: TrailStore, b: TrailStore) {
        assertEquals(a.tileCount, b.tileCount)
        a.forEachTile { t ->
            val u = b.tile(t.tx, t.tz)!!
            assertEquals(t.lastStamp, u.lastStamp)
            for (j in 0 until TrailStore.TILE_TEXELS) for (i in 0 until TrailStore.TILE_TEXELS) {
                assertEquals(t.depthAt(i, j), u.depthAt(i, j))
                assertSame(t.surfaceAt(i, j), u.surfaceAt(i, j))
            }
        }
    }

    @Test
    fun ASection_RoundTripsByteForByte() {
        val store = trodden()
        assertTrue(store.tileCount >= 3)
        val bytes = TrailStateService.snapshot("terrain/A", 77L, store)
        assertEquals(TrailStateService.Header("terrain/A", 77L, store.tileCount), TrailStateService.header(bytes))

        val restored = TrailStore()
        assertTrue(TrailStateService.restore(bytes, restored, 77L))
        assertSameTrails(store, restored)
        assertArrayEquals(bytes, TrailStateService.snapshot("terrain/A", 77L, restored), "encode(decode(x)) == x")
        assertTrue(bytes.size < store.tileCount * 6400, "deflated: ${bytes.size} bytes for ${store.tileCount} tiles")

        // A restored store keeps fading as the saved one would have
        store.decay(400f, TrailDecay.SURFACE, 64)
        restored.decay(400f, TrailDecay.SURFACE, 64)
        assertSameTrails(store, restored)
    }

    @Test
    fun AnEmptyStore_AndAChangedWorld() {
        val empty = TrailStateService.snapshot("t", 1L, TrailStore())
        val target = trodden()
        assertTrue(TrailStateService.restore(empty, target, 1L))
        assertEquals(0, target.tileCount, "an empty section replaces what was there")

        val other = trodden()
        assertFalse(TrailStateService.restore(TrailStateService.snapshot("t", 1L, trodden()), other, 2L))
        assertEquals(0, other.tileCount, "a patch changed the ground under the save: the trails no longer fit it")
    }

    @Test
    fun Restoring_MakesTheDeformationFieldRefreshEverything() {
        val store = TrailStore()
        val since = store.revision
        TrailStateService.restore(TrailStateService.snapshot("t", 0L, trodden()), store)
        assertFalse(store.changesSince(since, ArrayList(), ArrayList()), "a reset: the field refills from the store")
        assertTrue(store.depthAt(1.02f, 1.02f) > 0f)
        // Stamping after a restore lands in the restored tiles
        store.stamp(1f, 1f, 1f, 1f, 0.2f, 1f, TrailStampKind.FOOT, 50f, beach)
        assertEquals(trodden().tileCount, store.tileCount)
    }

    private val sand = Biome(layerRules = listOf(LayerRule(0)))

    private fun terrain() = TerrainComponent(
        sizeMetres = 64f, chunkQuads = 16, recipe = TerrainPreset.FLAT.recipe(), biomes = mutableListOf(sand),
        streaming = TerrainStreaming.OFF, seedName = "terrain/T",
    )

    private fun running(): Pair<Scene, TerrainComponent> {
        val t = terrain()
        val scene = Scene("Beach").apply { addChild(GameObject("Beach").addComponent(t)) }
        t.runtime.ensureBuilt(t.key(3L), parallel = false)
        return scene to t
    }

    @Test
    fun SaveThenLoad_IntoAFreshRun_RestoresTheTrails_EvenBeforeTheFirstBuild() {
        val saves = GameSaves(SaveGameStore(dir))
        val (scene, t) = running()
        val queries = SurfaceQueries().apply { addTerrain(t.runtime, t.effectiveLayers(), 0f, 0f, 0f) }
        assertTrue(queries.stamp(1f, 1f, 9f, 2f, 0.15f, 1f, TrailStampKind.WHEEL))
        saves.save("slot", scene)
        val saved = TrailStateService.snapshot(terrainId(t), 0L, t.runtime.trails)

        val (fresh, freshTerrain) = running()
        assertEquals(0, freshTerrain.runtime.trails.tileCount)
        assertTrue(saves.load("slot", fresh))
        assertSameTrails(t.runtime.trails, freshTerrain.runtime.trails)
        assertArrayEquals(saved, TrailStateService.snapshot(terrainId(t), 0L, freshTerrain.runtime.trails))

        // Loaded before the terrain is built (the loading screen restores before the spawn prefetch): the first
        // build is not a world change, so the trails stay
        val unbuilt = terrain()
        val early = Scene("Beach").apply { addChild(GameObject("Beach").addComponent(unbuilt)) }
        assertTrue(saves.load("slot", early))
        unbuilt.runtime.ensureBuilt(unbuilt.key(3L), parallel = false)
        assertSameTrails(t.runtime.trails, unbuilt.runtime.trails)
    }

    @Test
    fun ASaveWithoutTrails_ClearsThem() {
        val (scene, t) = running()
        t.runtime.trails.stamp(1f, 1f, 1f, 1f, 0.2f, 1f, TrailStampKind.FOOT, 0f) { _, _ -> SurfaceTypes.SNOW }
        val save = GameSaves(SaveGameStore(dir)).capture(scene)
        assertTrue(save[SaveSections.terrainTrails(terrainId(t))] != null)

        GameSaves(SaveGameStore(dir)).apply(SaveGame(), scene)
        assertEquals(0, t.runtime.trails.tileCount, "an older save (no SKTR section) loads with no trails")
    }
}
