package com.pafoid.skate.engine.terrain.surface

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.FRESH_SNOW_CLEAR_INTERVAL
import com.pafoid.skate.engine.ecs.systems.TerrainSystem
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.LayerRule
import com.pafoid.skate.engine.terrain.TerrainPreset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.cos

/** REN-65 (REN-44 §7, Q3): global snow cover: the weight, the surface queries, and the fresh-snowfall trail reset. */
class SnowCoverTest {
    private fun ny(degrees: Double) = cos(Math.toRadians(degrees)).toFloat()

    @Test
    fun weight_HighFlatGroundFirst_TheSnowLineComesDownWithTheCover() {
        assertEquals(0f, SnowCover.weight(0f, 64f, 64f, 1f), "no cover, no snow")
        assertEquals(1f, SnowCover.weight(1f, 0f, 64f, 1f), 1e-6f, "snowed in: flat ground at the terrain's origin is white")
        // Half cover: the snow line is half way up
        assertEquals(0f, SnowCover.weight(0.5f, 20f, 64f, 1f), "below the line, minus the fade band")
        assertEquals(1f, SnowCover.weight(0.5f, 40f, 64f, 1f), 1e-6f, "above the line")
        val fading = SnowCover.weight(0.5f, 30f, 64f, 1f)
        assertTrue(fading > 0f && fading < 1f, "fades just below the line: $fading")
        // A thin cover only dusts the peaks
        assertEquals(0.4f, SnowCover.weight(0.1f, 64f, 64f, 1f), 1e-6f)
        // Covers above 1 count as 1; a flat terrain still has a fade band
        assertEquals(SnowCover.weight(1f, 0f, 64f, 1f), SnowCover.weight(3f, 0f, 64f, 1f))
        assertEquals(1f, SnowCover.weight(1f, 0f, 0f, 1f), 1e-6f)
    }

    @Test
    fun weight_SteepSlopesStayBare_ThickerSnowHoldsOnSteeperOnes() {
        assertEquals(0f, SnowCover.weight(0.3f, 64f, 64f, ny(40.0)), "40° sheds a thin cover")
        assertEquals(1f, SnowCover.weight(1f, 64f, 64f, ny(40.0)), 1e-6f, "a full cover holds up to 45°")
        assertEquals(0f, SnowCover.weight(1f, 64f, 64f, ny(60.0)), "cliffs stay bare")
    }

    @Test
    fun snowLayer_IsTheFirstSnowSurface() {
        assertEquals(3, SnowCover.snowLayer(listOf(SurfaceTypes.SAND, SurfaceTypes.GRASS, SurfaceTypes.ROCK, SurfaceTypes.SNOW)))
        assertEquals(-1, SnowCover.snowLayer(listOf(SurfaceTypes.SAND)))
    }

    /** A flat 16 m sand terrain (height 0, height scale 64 m) in a scene with [env]. */
    private fun scene(env: EnvironmentComponent, ruleLayer: Int = 0): Pair<Scene, TerrainComponent> {
        val t = TerrainComponent(sizeMetres = 16f, sampleSpacing = 1f, chunkQuads = 8).apply {
            recipe = TerrainPreset.FLAT.recipe()
            biomes.clear()
            biomes += Biome("all", layerRules = listOf(LayerRule(layer = ruleLayer)))
            runtime.ensureBuilt(key(1L), parallel = false)
        }
        val scene = Scene("S").apply {
            addComponent(env)
            addChild(GameObject("Ground").addComponent(Transform()).addComponent(t))
        }
        return scene to t
    }

    @Test
    fun surfaceQueries_FeelTheSnowCover_ReadFromTheTerrainsScene() {
        val env = EnvironmentComponent()
        val (scene, _) = scene(env)
        val queries = SurfaceQueries()
        val blend = SurfaceBlend()
        queries.refresh(scene.children, null, 0f)
        assertSame(SurfaceTypes.SAND, queries.surfaceAt(2f, 2f))

        env.snowCover = 1f
        queries.refresh(scene.children, null, 0f)
        assertEquals(1f, queries.snowCover)
        assertSame(SurfaceTypes.SNOW, queries.surfaceAt(2f, 2f))
        queries.blendAt(2f, 2f, blend)
        assertSame(SurfaceTypes.SNOW, blend.first); assertEquals(1f, blend.firstWeight, 1e-6f)

        // Nearly snowed in: the ground at the origin is mostly snow, a little sand shows through
        env.snowCover = 0.97f
        queries.refresh(scene.children, null, 0f)
        val w = SnowCover.weight(0.97f, 0f, 64f, 1f)
        assertTrue(w > 0.5f && w < 1f, "$w")
        queries.blendAt(2f, 2f, blend)
        assertSame(SurfaceTypes.SNOW, blend.first); assertEquals(w, blend.firstWeight, 1e-5f)
        assertSame(SurfaceTypes.SAND, blend.second)

        env.snowCover = 0.5f // the snow line is far above this flat ground
        queries.refresh(scene.children, null, 0f)
        assertSame(SurfaceTypes.SAND, queries.surfaceAt(2f, 2f))

        env.snowCover = 1f; env.enabled = false
        queries.refresh(scene.children, null, 0f)
        assertSame(SurfaceTypes.SAND, queries.surfaceAt(2f, 2f), "a disabled environment lays no snow")
    }

    @Test
    fun trailStore_ClearSurface_FlattensOnlyThatSurfacesTrails() {
        val store = TrailStore()
        store.stamp(1f, 1f, 1f, 1f, 0.2f, 1f, TrailStampKind.FOOT, 0f) { _, _ -> SurfaceTypes.SAND }
        store.stamp(1.5f, 1f, 1.5f, 1f, 0.2f, 1f, TrailStampKind.FOOT, 0f) { _, _ -> SurfaceTypes.SNOW }
        store.stamp(10f, 1f, 10f, 1f, 0.2f, 1f, TrailStampKind.FOOT, 0f) { _, _ -> SurfaceTypes.SNOW }
        assertEquals(2, store.tileCount)
        val seen = store.revision

        assertTrue(store.clearSurface(SurfaceTypes.SNOW) > 0)
        assertEquals(0f, store.depthAt(1.5f, 1f))
        assertTrue(store.depthAt(1f, 1f) > 0f, "the sand trail stays")
        assertEquals(1, store.tileCount, "the all-snow tile is deleted")
        val changed = ArrayList<TrailTile>(); val removed = ArrayList<Long>()
        assertTrue(store.changesSince(seen, changed, removed))
        assertEquals(1, changed.size); assertEquals(1, removed.size)
        assertEquals(0, store.clearSurface(SurfaceTypes.SNOW))
    }

    @Test
    fun terrainSystem_FreshSnowfall_ClearsSnowTrails_WhenTheCoverRises() {
        val env = EnvironmentComponent(snowCover = 0.2f)
        val (scene, t) = scene(env, ruleLayer = 3) // the default set's layer 3 is snow
        scene.isRunning = true // Play
        val system = TerrainSystem(debounceSeconds = 0f).apply { init(scene) }
        system.update(0f)
        val queries = SurfaceQueries().apply { addTerrain(t.runtime, t.effectiveLayers(), 0f, 0f, 0f) }
        fun stamp() = assertTrue(queries.stamp(1f, 1f, 0.3f, 1f, TrailStampKind.FOOT))

        stamp()
        env.snowCover = 0.5f
        system.update(0.1f)
        assertEquals(1, t.runtime.trails.tileCount, "off by default: tracks stay")

        env.freshSnowResetsTrails = true
        system.update(0.1f)
        assertEquals(1, t.runtime.trails.tileCount, "the cover did not change")
        env.snowCover = 0.3f
        system.update(0.1f)
        assertEquals(1, t.runtime.trails.tileCount, "melting does not fill tracks")
        env.snowCover = 0.6f
        system.update(0.1f)
        assertEquals(0, t.runtime.trails.tileCount, "fresh snowfall")
    }

    /** A terrain with one foot stamp in snow, a fresh-snow environment at [cover], and its system after one update. */
    private fun snowed(cover: Float, running: Boolean): Triple<EnvironmentComponent, TerrainComponent, TerrainSystem> {
        val env = EnvironmentComponent(snowCover = cover, freshSnowResetsTrails = true)
        val (scene, t) = scene(env, ruleLayer = 3)
        scene.isRunning = running
        val system = TerrainSystem(debounceSeconds = 0f).apply { init(scene) }
        system.update(0f)
        val queries = SurfaceQueries().apply { addTerrain(t.runtime, t.effectiveLayers(), 0f, 0f, 0f) }
        assertTrue(queries.stamp(1f, 1f, 0.3f, 1f, TrailStampKind.FOOT))
        return Triple(env, t, system)
    }

    @Test
    fun terrainSystem_FreshSnowfall_OnlyInPlay_AndStartingPlayIsNoSnowfall() {
        // ECS-46 review: the reset is documented for Play; editing the slider in the editor keeps the trails.
        val (env, t, system) = snowed(0.2f, running = false)
        env.snowCover = 0.6f
        system.update(0.1f)
        assertEquals(1, t.runtime.trails.tileCount, "edit mode: no reset")

        system.scene.isRunning = true // Play starts with the cover already raised: nothing fell during Play
        system.update(0.1f)
        assertEquals(1, t.runtime.trails.tileCount, "the raise in edit mode was recorded")
    }

    @Test
    fun terrainSystem_ANewSceneStartsANewSnowHistory() {
        // ECS-46 review: the last cover belonged to the previous scene, so loading a snowier one looked like snowfall.
        val (_, _, system) = snowed(0.1f, running = true)
        val (_, next, _) = snowed(0.8f, running = true)
        val nextScene = generateSequence(next.gameObject) { it.parent }.filterIsInstance<Scene>().first()
        system.init(nextScene)
        system.update(0.1f)
        assertEquals(1, next.runtime.trails.tileCount, "the loaded scene's trails stay")
    }

    @Test
    fun terrainSystem_ACoverPushedPastOne_IsNoSnowfall() {
        val (env, t, system) = snowed(1f, running = true)
        env.snowCover = 1.5f // a script: drawn as 1, nothing changes on screen
        system.update(0.1f)
        assertEquals(1, t.runtime.trails.tileCount)
    }

    @Test
    fun terrainSystem_ARampOverManyFrames_ClearsABoundedNumberOfTimes_AndOnceMoreAfterIt() {
        val env = EnvironmentComponent(snowCover = 0f, freshSnowResetsTrails = true)
        val (scene, t) = scene(env, ruleLayer = 3)
        scene.isRunning = true // Play (ECS-46: fresh snowfall clears only in Play)
        val system = TerrainSystem(debounceSeconds = 0f).apply { init(scene) }
        system.update(0f)
        val queries = SurfaceQueries().apply { addTerrain(t.runtime, t.effectiveLayers(), 0f, 0f, 0f) }

        // 10 s ramp from 0 to 1 at 60 fps: 600 rising frames
        val frames = 600
        val dt = 1f / 60f
        for (f in 1..frames) {
            env.snowCover = f / frames.toFloat()
            if (f == frames - 1) assertTrue(queries.stamp(1f, 1f, 0.3f, 1f, TrailStampKind.FOOT), "a track made just before the ramp ends")
            system.update(dt)
        }
        val during = system.snowfallClears
        val bound = (frames * dt / FRESH_SNOW_CLEAR_INTERVAL).toInt() + 1
        assertTrue(during in 1..bound, "$during clears for $frames rising frames (at most $bound)")
        assertEquals(1, t.runtime.trails.tileCount, "the last track waits for the next allowed clear")

        repeat((FRESH_SNOW_CLEAR_INTERVAL / dt).toInt() + 1) { system.update(dt) }
        assertEquals(during + 1, system.snowfallClears, "one clear after the ramp")
        assertEquals(0, t.runtime.trails.tileCount)
        repeat(120) { system.update(dt) }
        assertEquals(during + 1, system.snowfallClears, "a steady cover clears nothing")
    }

    @Test
    fun terrainSystem_EnablingASnowyEnvironment_CountsAsASnowfall() {
        val env = EnvironmentComponent(snowCover = 0.5f, freshSnowResetsTrails = true).apply { enabled = false }
        val (scene, t) = scene(env, ruleLayer = 3)
        scene.isRunning = true // Play (ECS-46: fresh snowfall clears only in Play)
        val system = TerrainSystem(debounceSeconds = 0f).apply { init(scene) }
        system.update(0f)
        SurfaceQueries().apply { addTerrain(t.runtime, t.effectiveLayers(), 0f, 0f, 0f) }.stamp(1f, 1f, 0.3f, 1f, TrailStampKind.FOOT)
        system.update(0.1f)
        assertEquals(1, t.runtime.trails.tileCount, "a disabled environment lays no snow")
        env.enabled = true // reads as cover 0 -> 0.5
        system.update(0.1f)
        assertEquals(0, t.runtime.trails.tileCount)
    }

    @Test
    fun environmentFields_AreSaved_OlderScenesReadNoSnow_AndResetClearsThem() {
        val json = Serializer().json
        val saved = json.encodeToString(Component.serializer(), EnvironmentComponent(snowCover = 0.7f, freshSnowResetsTrails = true))
        val back = json.decodeFromString(Component.serializer(), saved) as EnvironmentComponent
        assertEquals(0.7f, back.snowCover); assertTrue(back.freshSnowResetsTrails)
        val older = saved.replace(Regex(""",?\s*"snowCover"\s*:\s*0\.7"""), "").replace(Regex(""",?\s*"freshSnowResetsTrails"\s*:\s*true"""), "")
        assertFalse("snow" in older.lowercase())
        assertEquals(0f, (json.decodeFromString(Component.serializer(), older) as EnvironmentComponent).snowCover)
        back.reset()
        assertEquals(0f, back.snowCover); assertFalse(back.freshSnowResetsTrails)
    }
}
