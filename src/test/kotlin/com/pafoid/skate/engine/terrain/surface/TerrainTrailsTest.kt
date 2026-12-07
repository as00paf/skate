package com.pafoid.skate.engine.terrain.surface

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.systems.TerrainSystem
import com.pafoid.skate.engine.environment.WaterQueries
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.LayerRule
import com.pafoid.skate.engine.terrain.TerrainPreset
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** REN-61 (REN-44 §4.2, §10): trails pressed into a terrain through [SurfaceQueries], kept across chunk unloads. */
class TerrainTrailsTest {
    private val queries = SurfaceQueries()

    /** A flat 16 m terrain (2 × 2 chunks of 8 m), every biome rule on [ruleLayer] (0 = sand by role, 2 = rock). */
    private fun terrain(ruleLayer: Int = 0) = TerrainComponent(sizeMetres = 16f, sampleSpacing = 1f, chunkQuads = 8).apply {
        recipe = TerrainPreset.FLAT.recipe()
        biomes.clear()
        biomes += Biome("all", layerRules = listOf(LayerRule(layer = ruleLayer)))
        runtime.ensureBuilt(key(1L), parallel = false)
    }

    @Test
    fun AStampThroughTheQueries_LandsInTheTerrainUnderIt_InTerrainLocalSpace() {
        val t = terrain()
        queries.addTerrain(t.runtime, t.effectiveLayers(), 100f, 0f, 50f)
        assertTrue(queries.stamp(101.025f, 52.025f, 0.2f, 1f, TrailStampKind.FOOT))
        assertEquals(SurfaceTypes.SAND.sinkDepth, t.runtime.trails.depthAt(1.03f, 2.03f), 1e-4f)
        assertFalse(queries.stamp(0f, 0f, 0.2f, 1f, TrailStampKind.FOOT), "no terrain there")
    }

    @Test
    fun RockAndWaterAboveTheGround_TakeNoStamp() {
        val rock = terrain(ruleLayer = 2)
        queries.addTerrain(rock.runtime, rock.effectiveLayers(), 0f, 0f, 0f)
        assertFalse(queries.stamp(1f, 1f, 0.2f, 1f, TrailStampKind.FOOT))

        val sand = terrain()
        val pool = GameObject("Pool").apply {
            addComponent(Transform(Vector3f(0f, 0.5f, 0f)).also { it.worldMatrix.translation(0f, 0.5f, 0f) })
            addComponent(WaterComponent(sizeX = 4f, sizeZ = 4f, depth = 2f, waves = mutableListOf()))
        }
        queries.clear(WaterQueries().apply { refresh(listOf(pool), null) }, 0f)
        queries.addTerrain(sand.runtime, sand.effectiveLayers(), 0f, 0f, 0f)
        assertFalse(queries.stamp(0.5f, 0.5f, 0.2f, 1f, TrailStampKind.FOOT), "under a pool: water, no trail")
        assertTrue(queries.stamp(5f, 5f, 0.2f, 1f, TrailStampKind.FOOT), "beside it the beach takes the footprint")
    }

    @Test
    fun Trails_SurviveChunkUnloadAndReload_AndAreStampedEvenWhereNoChunkIsResident() {
        val t = terrain()
        queries.addTerrain(t.runtime, t.effectiveLayers(), 0f, 0f, 0f)
        queries.stamp(-4.975f, -4.975f, 0.2f, 1f, TrailStampKind.FOOT)
        val depth = t.runtime.trails.depthAt(-4.97f, -4.97f)
        assertTrue(depth > 0f)

        val chunk = t.runtime.removeChunk(0, 0)!!
        assertEquals(depth, t.runtime.trails.depthAt(-4.97f, -4.97f), "unloading the chunk keeps its trails")
        assertTrue(queries.stamp(-2.975f, -2.975f, 0.2f, 1f, TrailStampKind.FOOT), "far away, the biome rules still say sand")
        t.runtime.putChunk(chunk)
        assertEquals(depth, t.runtime.trails.depthAt(-4.97f, -4.97f), "and reloading it shows them again")
        assertTrue(t.runtime.trails.depthAt(-2.97f, -2.97f) > 0f)

        // Disabling the terrain frees its chunks, rebuilding the same world keeps its trails
        val key = t.runtime.key!!
        t.runtime.clear()
        t.runtime.ensureBuilt(key, parallel = false)
        assertEquals(depth, t.runtime.trails.depthAt(-4.97f, -4.97f))
    }

    @Test
    fun AWorldChange_ClearsTheTrails_AStreamingChangeDoesNot() {
        val t = terrain()
        queries.addTerrain(t.runtime, t.effectiveLayers(), 0f, 0f, 0f)
        queries.stamp(1f, 1f, 0.2f, 1f, TrailStampKind.FOOT)
        val key = t.runtime.key!!

        t.runtime.ensureBuilt(key.copy(streamed = true), parallel = false)
        assertEquals(1, t.runtime.trails.tileCount, "streaming on or off is the same world")
        t.runtime.ensureBuilt(key.copy(seedOffset = 1), parallel = false)
        assertEquals(0, t.runtime.trails.tileCount, "a reroll is a new world")
    }

    @Test
    fun TerrainSystem_FadesTrailsInGameTime_UnderTheScenesOverride() {
        val t = terrain()
        val env = EnvironmentComponent(trailDecay = TrailDecay.FAST)
        val scene = Scene("S").apply {
            addComponent(env)
            addChild(GameObject("Beach").addComponent(Transform()).addComponent(t))
        }
        val system = TerrainSystem(debounceSeconds = 0f).apply { init(scene) }
        system.update(0f)
        queries.addTerrain(t.runtime, t.effectiveLayers(), 0f, 0f, 0f)
        queries.stamp(1f, 1f, 0.2f, 1f, TrailStampKind.FOOT)

        repeat(20) { system.update(1f) }
        assertEquals(1, t.runtime.trails.tileCount, "the editor (not running) never fades trails")
        scene.isRunning = true
        repeat(TrailStore.FAST_RECOVERY_SECONDS.toInt() + 1) { system.update(1f) }
        assertEquals(0, t.runtime.trails.tileCount, "Fast fades even sand in 10 s")

        env.trailDecay = TrailDecay.NEVER
        queries.stamp(1f, 1f, 0.2f, 1f, TrailStampKind.FOOT)
        repeat(30) { system.update(60f) }
        assertEquals(1, t.runtime.trails.tileCount)
        assertSame(SurfaceTypes.SAND, t.runtime.trails.surfaceAt(1.01f, 1.01f))
    }

    @Test
    fun TheSceneOverride_IsSaved_OlderScenesReadBySurface_AndResetRestoresIt() {
        val json = Serializer().json
        val saved = json.encodeToString(Component.serializer(), EnvironmentComponent(trailDecay = TrailDecay.NEVER))
        assertEquals(TrailDecay.NEVER, (json.decodeFromString(Component.serializer(), saved) as EnvironmentComponent).trailDecay)
        val older = saved.replace(Regex(""",?\s*"trailDecay"\s*:\s*"NEVER""""), "")
        assertFalse("trailDecay" in older)
        assertEquals(TrailDecay.SURFACE, (json.decodeFromString(Component.serializer(), older) as EnvironmentComponent).trailDecay)

        val env = EnvironmentComponent(trailDecay = TrailDecay.NEVER)
        env.reset()
        assertEquals(TrailDecay.SURFACE, env.trailDecay)
    }
}
