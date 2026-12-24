package com.pafoid.skate.engine.assets.save

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.LayerRule
import com.pafoid.skate.engine.terrain.ScatterRule
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.scatter.TerrainScatter
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File

private const val SEED = 5L

class GameSavesTest {
    @TempDir
    lateinit var dir: File

    private val crates = Biome(layerRules = listOf(LayerRule(0)), scatter = listOf(
        ScatterRule(id = "crates", model = "crate.obj", densityPer100m2 = 3f, minSpacing = 4f, maxSlope = 90f),
    ))

    private fun running(asset: String = ""): Pair<Scene, TerrainComponent> {
        val terrain = TerrainComponent(
            sizeMetres = 256f, chunkQuads = 32, heightScaleMetres = 20f, recipe = TerrainPreset.ROLLING_HILLS.recipe(),
            biomes = mutableListOf(crates), streaming = TerrainStreaming.OFF, seedName = "terrain/C", asset = asset,
        )
        val scene = Scene("Island").apply { addChild(GameObject("Terrain").addComponent(terrain)) }
        terrain.runtime.ensureBuilt(terrain.key(SEED), parallel = false)
        return scene to terrain
    }

    @Test
    fun SaveThenLoad_IntoAFreshRun_GivesTheSameTerrainState() {
        val saves = GameSaves(SaveGameStore(dir))
        val (scene, terrain) = running()
        val rt = terrain.runtime
        val chunk = rt.chunks.first { it.scatter.size > 1 }
        val broken = TerrainScatter.keyOf(rt, chunk, chunk.scatter.first()).orFail()
        assertTrue(TerrainScatter.remove(rt, broken))
        rt.stateTime = 42.5f
        saves.save("slot1", scene)

        val (fresh, freshTerrain) = running()
        assertFalse(freshTerrain.runtime.scatterState.hidesPlaced(broken))
        assertTrue(saves.load("slot1", fresh))
        val loaded = freshTerrain.runtime
        assertEquals(rt.scatterState.snapshot(), loaded.scatterState.snapshot())
        assertTrue(loaded.scatterState.hidesPlaced(broken))
        assertEquals(42.5f, loaded.stateTime)
        val c = loaded.chunk(chunk.cx, chunk.cz).orFail()
        assertTrue(TerrainScatter.hidden(loaded, c, c.scatter.first()))
        assertFalse(TerrainScatter.hidden(loaded, c, c.scatter.last()))
    }

    @Test
    fun Load_BeforeTheFirstBuild_SurvivesTheBuild() {
        val saves = GameSaves(SaveGameStore(dir))
        val (scene, terrain) = running()
        val chunk = terrain.runtime.chunks.first { it.scatter.isNotEmpty() }
        val broken = TerrainScatter.keyOf(terrain.runtime, chunk, chunk.scatter.first()).orFail()
        TerrainScatter.remove(terrain.runtime, broken)
        saves.save("s", scene)

        val unbuilt = TerrainComponent(
            sizeMetres = 256f, chunkQuads = 32, heightScaleMetres = 20f, recipe = TerrainPreset.ROLLING_HILLS.recipe(),
            biomes = mutableListOf(crates), streaming = TerrainStreaming.OFF, seedName = "terrain/C",
        )
        val fresh = Scene("Island").apply { addChild(GameObject("Terrain").addComponent(unbuilt)) }
        assertTrue(saves.load("s", fresh))
        unbuilt.runtime.ensureBuilt(unbuilt.key(SEED), parallel = false)
        assertTrue(unbuilt.runtime.scatterState.hidesPlaced(broken))
    }

    @Test
    fun TerrainsAreKeyedByAssetGuid_ElseSeedName() {
        val (withAsset, _) = running(asset = "guid-1")
        val (plain, _) = running()
        val saves = GameSaves(SaveGameStore(dir))
        assertTrue(SaveSections.terrain("guid-1") in saves.capture(withAsset).names)
        assertTrue(SaveSections.terrain("terrain/C") in saves.capture(plain).names)
    }

    @Test
    fun Save_KeepsSectionsItDoesNotWrite_AndParticipantsRoundTrip() {
        val store = SaveGameStore(dir)
        store.save("s", SaveGame(mapOf("terrain/other-scene" to byteArrayOf(1, 2), SaveSections.game("score") to byteArrayOf(0))))
        val saves = GameSaves(store)
        var score = byteArrayOf(9)
        saves.register(object : SaveParticipant {
            override fun write(save: SaveGame) = save.put(SaveSections.game("score"), score)
            override fun read(save: SaveGame) { score = save[SaveSections.game("score")].orFail() }
        })
        val (scene, _) = running()
        saves.save("s", scene)
        val written = store.load("s").orFail()
        assertArrayEquals(byteArrayOf(1, 2), written["terrain/other-scene"])
        assertArrayEquals(byteArrayOf(9), written[SaveSections.game("score")])
        score = byteArrayOf(0)
        saves.load("s", running().first)
        assertArrayEquals(byteArrayOf(9), score)
    }

    @Test
    fun Load_EmptySlotIsFalse_AndAnotherEnginesSaveThrows() {
        assertFalse(GameSaves(SaveGameStore(dir)).load("none", running().first))
        SaveGameStore(dir, engineVersion = "0.0.1").save("old", SaveGame())
        assertThrows<SaveVersionMismatchException> { GameSaves(SaveGameStore(dir, engineVersion = "0.0.2")).load("old", running().first) }
    }
}
