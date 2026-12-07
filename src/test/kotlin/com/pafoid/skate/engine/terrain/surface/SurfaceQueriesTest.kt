package com.pafoid.skate.engine.terrain.surface

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainLayer
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.environment.WaterQueries
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.LayerRule
import com.pafoid.skate.engine.terrain.TerrainChunkData
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.TerrainWeights
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/** REN-60 (REN-44 §3.2–3.3, §10): which surface is where, on terrain, meshes and water. */
class SurfaceQueriesTest {
    private val queries = SurfaceQueries()

    /** A flat 16 m terrain at the world origin: 2 × 2 chunks of 8 quads at 1 m, every biome rule on [ruleLayer]. */
    private fun terrain(ruleLayer: Int = 0) = TerrainComponent(sizeMetres = 16f, sampleSpacing = 1f, chunkQuads = 8).apply {
        recipe = TerrainPreset.FLAT.recipe()
        biomes.clear()
        biomes += Biome("all", layerRules = listOf(LayerRule(layer = ruleLayer)))
        runtime.ensureBuilt(key(1L), parallel = false)
    }

    private fun TerrainComponent.add(at: Vector3f = Vector3f()) = queries.addTerrain(runtime, effectiveLayers(), at.x, at.y, at.z)

    /** Chunk (0, 0) covers local -8..0 on both axes; sample (i, j) sits at (-8 + i, -8 + j). */
    private fun TerrainComponent.chunk00(): TerrainChunkData = runtime.chunk(0, 0)!!

    private fun TerrainChunkData.setWeights(i: Int, j: Int, vararg layerBytes: Pair<Int, Int>) {
        val n = chunkQuads + 1
        val o = (j * n + i) * TerrainWeights.LAYERS
        for (l in 0 until TerrainWeights.LAYERS) splat!![o + l] = 0
        for ((l, b) in layerBytes) splat!![o + l] = b.toByte()
    }

    private fun pool(at: Vector3f, depth: Float = 2f) = GameObject("Pool").apply {
        addComponent(Transform(Vector3f(at)).also { it.worldMatrix.translation(at) })
        addComponent(WaterComponent(sizeX = 4f, sizeZ = 4f, depth = depth, waves = mutableListOf()))
    }

    @Test
    fun SurfaceAt_IsTheDominantLayersSurface_AtTheNearestSample() {
        val t = terrain()
        t.chunk00().setWeights(2, 2, 0 to 100, 2 to 155)
        t.add()

        // Sample (2, 2) is at (-6, -6); 0.3 m away still reads it
        assertSame(SurfaceTypes.ROCK, queries.surfaceAt(-6.3f, -5.8f))
        assertSame(SurfaceTypes.SAND, queries.surfaceAt(-4f, -4f), "layer 0 of the default set is sand")
    }

    @Test
    fun SurfaceAt_UsesTheLayersOwnSurface_OverItsRole() {
        val t = terrain(ruleLayer = 1)
        t.layers[1] = t.layers[1].copy(surface = "ice")
        t.add()
        assertSame(SurfaceTypes.ICE, queries.surfaceAt(3f, 3f))
    }

    @Test
    fun SurfaceAt_OffEveryTerrain_IsTheDefault_AndATerrainMovedByItsTransformMovesItsSurface() {
        val t = terrain(ruleLayer = 3)
        t.add(Vector3f(100f, 0f, 0f))
        assertSame(SurfaceTypes.DEFAULT, queries.surfaceAt(0f, 0f))
        assertSame(SurfaceTypes.SNOW, queries.surfaceAt(100f, 0f))
    }

    @Test
    fun WaterAboveTheGround_Wins_WaterBelowItDoesNot() {
        val t = terrain(ruleLayer = 0)
        val water = WaterQueries().apply { refresh(listOf(pool(Vector3f(0f, 0.5f, 0f)), pool(Vector3f(5f, -3f, 5f))), null) }
        queries.clear(water, 0f)
        t.add()

        assertSame(SurfaceTypes.WATER, queries.surfaceAt(0f, 0f), "a shallow pool on sand splashes")
        assertSame(SurfaceTypes.SAND, queries.surfaceAt(5f, 5f), "water under the ground is not the surface")
        assertSame(SurfaceTypes.WATER, queries.blendAt(0f, 0f, SurfaceBlend()).first)
    }

    @Test
    fun ChunkNotResident_FallsBackToTheBiomeRules() {
        val t = terrain(ruleLayer = 3)
        t.add()
        assertSame(SurfaceTypes.SNOW, queries.surfaceAt(-4f, -4f))

        t.runtime.removeChunk(0, 0)
        assertSame(SurfaceTypes.SNOW, queries.surfaceAt(-4f, -4f), "far away the overview rules give the same layer, not layer 0")
    }

    @Test
    fun BlendAt_TopTwoSurfaces_SumToOne_AndLayersSharingASurfaceAddUp() {
        val t = terrain()
        val c = t.chunk00()
        c.setWeights(2, 2, 0 to 255)
        c.setWeights(3, 2, 2 to 255)
        c.setWeights(2, 3, 0 to 255)
        c.setWeights(3, 3, 2 to 255)
        t.add()

        val blend = queries.blendAt(-5.5f, -5.5f, SurfaceBlend())
        assertEquals(setOf(SurfaceTypes.SAND, SurfaceTypes.ROCK), setOf(blend.first, blend.second))
        assertEquals(0.5f, blend.firstWeight, 1e-4f)
        assertEquals(1f, blend.firstWeight + blend.secondWeight, 1e-6f)

        // Layers 0 and 1 both sand: one surface, weight 1
        t.layers[1] = t.layers[1].copy(surface = "sand")
        c.setWeights(5, 5, 0 to 128, 1 to 127)
        queries.clear(); t.add()
        val one = queries.blendAt(-3f, -3f, SurfaceBlend())
        assertSame(SurfaceTypes.SAND, one.first)
        assertEquals(1f, one.firstWeight, 1e-6f)
        assertEquals(0f, one.secondWeight)
    }

    @Test
    fun SurfaceOf_AMeshHit_ReadsItsMaterial_ATerrainHitReadsTheGround() {
        val t = terrain(ruleLayer = 2)
        val ground = GameObject("Terrain").apply {
            addComponent(Transform(Vector3f()))
            addComponent(t)
        }
        queries.refresh(listOf(ground), null, 0f)
        val ramp = GameObject("Ramp").apply { addComponent(RenderComponent(material = Material(surface = "plywood"))) }
        val bare = GameObject("Bare").apply { addComponent(RenderComponent()) }
        fun hit(go: GameObject?) = PhysicsHit(go, Vector3f(1f, 0f, 1f), Vector3f(0f, 1f, 0f), 0.5f)

        assertEquals(1, queries.terrainCount)
        assertSame(SurfaceTypes.PLYWOOD, queries.surfaceOf(hit(ramp)))
        assertSame(SurfaceTypes.DEFAULT, queries.surfaceOf(hit(bare)), "no material: concrete")
        assertSame(SurfaceTypes.ROCK, queries.surfaceOf(hit(ground)))
        assertSame(SurfaceTypes.ROCK, queries.surfaceOf(hit(null)))
    }

    @Test
    fun SurfaceOf_AMeshUnderWater_IsWater() {
        val water = WaterQueries().apply { refresh(listOf(pool(Vector3f(0f, 1f, 0f))), null) }
        queries.clear(water, 0f)
        val floor = GameObject("Floor").apply { addComponent(RenderComponent(material = Material(surface = "tile"))) }
        assertSame(SurfaceTypes.WATER, queries.surfaceOf(PhysicsHit(floor, Vector3f(0f, 0.5f, 0f), Vector3f(0f, 1f, 0f), 0f)))
        assertSame(SurfaceTypes.TILE, queries.surfaceOf(PhysicsHit(floor, Vector3f(0f, 2f, 0f), Vector3f(0f, 1f, 0f), 0f)))
    }

    @Test
    fun Tracker_SwitchesOnlyAfterTravellingIntoTheNewSurface() {
        val tracker = SurfaceTracker()
        assertSame(SurfaceTypes.SAND, tracker.update(SurfaceTypes.SAND, 0f, 0f))
        assertSame(SurfaceTypes.SAND, tracker.update(SurfaceTypes.ROCK, 0.05f, 0f), "border crossed: not yet")
        assertSame(SurfaceTypes.SAND, tracker.update(SurfaceTypes.SAND, 0.1f, 0f), "back on sand: the candidate is dropped")
        assertSame(SurfaceTypes.SAND, tracker.update(SurfaceTypes.ROCK, 0.15f, 0f))
        assertSame(SurfaceTypes.SAND, tracker.update(SurfaceTypes.ROCK, 0.30f, 0f), "0.15 m into rock")
        assertSame(SurfaceTypes.ROCK, tracker.update(SurfaceTypes.ROCK, 0.36f, 0f), "0.21 m into rock")
        tracker.reset()
        assertSame(SurfaceTypes.ICE, tracker.update(SurfaceTypes.ICE, 9f, 9f))
    }

    @Test
    fun Layers_WithoutASurface_UseTheirRole() {
        val layers = List(6) { TerrainLayer() }
        assertEquals(listOf("sand", "grass", "rock", "snow", "grass", "grass"), layers.mapIndexed { i, l -> l.surfaceType(i).id })
        assertSame(SurfaceTypes.DEFAULT, TerrainLayer(surface = "lava").surfaceType(0), "unknown ids read as concrete")
    }
}
