package com.pafoid.skate.engine.environment

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.ShoreMask
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.terrain.TerrainLayout
import com.pafoid.skate.engine.terrain.TerrainOverview
import com.pafoid.skate.engine.terrain.TerrainRuntime
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.ForkJoinPool
import kotlin.math.ceil

/**
 * Shared by the renderer, the underwater view and physics, so they all see one sea. [refresh] is cheap when nothing
 * changed. The mask is rebuilt on [executor] when the terrain, its overview, its position, the sea level or the shore
 * mask mode change; the previous mask stays in use meanwhile. Null [mask]: the sea is everywhere.
 */
class OceanRuntime {
    val waves = WaterWaves()

    /** Null: everywhere. */
    @Volatile
    var mask: OceanMask? = null
        private set

    /** So the renderer re-uploads its texture. */
    @Volatile
    var maskVersion = 0L
        private set

    var seaLevel = 0f
        private set

    // Compared field by field so an unchanged frame allocates nothing
    private var hasKey = false
    private var keyTerrain: TerrainRuntime? = null
    private var keyOverview: TerrainOverview? = null
    private var keyOverviewVersion = 0L
    private var keyTerrainVersion = 0L
    private var keyX = 0f
    private var keyY = 0f
    private var keyZ = 0f
    private var keySeaLevel = 0f
    @Volatile
    private var generation = 0L
    private var build: CompletableFuture<OceanMask?>? = null

    /** Starts a mask rebuild for [terrain] when its inputs changed. */
    fun refresh(ocean: OceanComponent, terrain: GameObject?, environment: EnvironmentComponent?, executor: Executor = ForkJoinPool.commonPool()) {
        seaLevel = ocean.seaLevel
        waves.configure(ocean.waves, ocean.windDrivenWaves, environment?.windSpeed ?: 0f, environment?.windDirection ?: 0f)
        val component = terrain?.getComponent<TerrainComponent>()?.takeIf { ocean.shoreMask == ShoreMask.AUTO }
        val runtime = component?.runtime?.takeIf { it.layout != null }
        val position = terrain?.getComponent<Transform>()?.worldMatrix
        if (runtime == null || position == null) {
            // A mask given by useMask stays
            if (!hasKey) return
            hasKey = false; keyTerrain = null; keyOverview = null
            build?.cancel(false); build = null
            generation++
            publish(null)
            return
        }
        val overview = runtime.overview
        val x = position.m30(); val y = position.m31(); val z = position.m32()
        if (hasKey && keyTerrain === runtime && keyOverview === overview && keyOverviewVersion == runtime.overviewVersion &&
            keyTerrainVersion == runtime.version && keyX == x && keyY == y && keyZ == z && keySeaLevel == ocean.seaLevel
        ) return
        hasKey = true; keyTerrain = runtime; keyOverview = overview; keyOverviewVersion = runtime.overviewVersion
        keyTerrainVersion = runtime.version; keyX = x; keyY = y; keyZ = z; keySeaLevel = ocean.seaLevel
        build?.cancel(false)
        val layout = runtime.layout!!
        val heights = runtime.heightField
        val seaLevel = ocean.seaLevel
        val ticket = ++generation
        // The stored future is the publishing stage, so awaitMask returns once the mask is in place
        build = CompletableFuture.supplyAsync({
            buildMask(layout, overview, { hx, hz -> heights?.heightAt(hx, hz) ?: 0f }, x, y, z, seaLevel)
        }, executor).thenApply { m -> if (generation == ticket) publish(m); m }
    }

    /** For tests and a dedicated server's first step. */
    fun awaitMask(): OceanMask? {
        build?.join()
        return mask
    }

    /** Full waves, as physics sees them; NaN where there is no sea. */
    fun surfaceY(x: Float, z: Float, t: Float): Float {
        val m = mask
        if (m != null && !m.isSea(x, z)) return Float.NaN
        return seaLevel + waves.heightAt(x, z, t)
    }

    /** The component was removed or the scene unloaded. */
    fun clear() {
        build?.cancel(false); build = null
        hasKey = false; keyTerrain = null; keyOverview = null
        generation++
        publish(null)
    }

    /** For tests; the next [refresh] whose inputs differ replaces it. */
    internal fun useMask(m: OceanMask?) = publish(m)

    private fun publish(m: OceanMask?) {
        mask = m
        maskVersion++
    }

    companion object {
        /**
         * At the overview's spacing (8 m), from the overview when there is one (streamed terrains), else from
         * [heightAt].
         */
        fun buildMask(
            layout: TerrainLayout, overview: TerrainOverview?, heightAt: (Float, Float) -> Float,
            x: Float, y: Float, z: Float, seaLevel: Float,
        ): OceanMask {
            val spacing = overview?.spacing ?: maxOf(TerrainOverview.DEFAULT_SPACING, layout.spacing)
            val side = overview?.samplesPerSide ?: (ceil(layout.size / spacing).toInt() + 1)
            val ox = x - layout.half; val oz = z - layout.half
            return OceanMask.build(ox, oz, spacing, side, seaLevel) { i, j ->
                y + (overview?.sample(i, j) ?: heightAt(-layout.half + i * spacing, -layout.half + j * spacing))
            }
        }

        /** The first enabled one under [root]. */
        fun find(root: GameObject): OceanComponent? {
            root.getComponent<OceanComponent>()?.takeIf { it.enabled }?.let { return it }
            for (child in root.children) find(child)?.let { return it }
            return null
        }

        /**
         * The largest built, enabled terrain under [root], the first on a tie. Other terrains are not in the mask: the
         * sea floods under them and their ground hides it by depth only.
         */
        fun findTerrain(root: GameObject): GameObject? {
            var best: GameObject? = null
            var bestSize = 0f
            fun visit(go: GameObject) {
                val terrain = go.getComponent<TerrainComponent>()
                val size = terrain?.takeIf { it.enabled }?.runtime?.layout?.size
                if (size != null && size > bestSize && go.getComponent<Transform>() != null) { best = go; bestSize = size }
                for (child in go.children) visit(child)
            }
            visit(root)
            return best
        }
    }
}
