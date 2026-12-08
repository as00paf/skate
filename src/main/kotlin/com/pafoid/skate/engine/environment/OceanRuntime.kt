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
 * Runtime state of an [OceanComponent] (REN-29 §6.7, §8.4), not serialized: its waves and its [OceanMask]. The
 * renderer, the underwater view and physics (task 20) share it, so they all see one sea.
 *
 * [refresh] once per frame (or step) from any of them: cheap when nothing changed. The mask is rebuilt on [executor]
 * when the terrain, its overview version, its position, the sea level or [OceanComponent.shoreMask] change; the
 * previous mask stays in use until the new one is ready. Without a terrain, or with `NONE`, [mask] is null: the sea is
 * everywhere.
 */
class OceanRuntime {
    /** The ocean's waves, configured by [refresh]. */
    val waves = WaterWaves()

    /** Where the sea is; null: everywhere. */
    @Volatile
    var mask: OceanMask? = null
        private set

    /** Bumped each time [mask] changes, so the renderer re-uploads its texture. */
    @Volatile
    var maskVersion = 0L
        private set

    var seaLevel = 0f
        private set

    private var key: Key? = null
    private var build: CompletableFuture<OceanMask?>? = null

    private data class Key(
        val terrain: TerrainRuntime?, val overview: TerrainOverview?, val overviewVersion: Long, val terrainVersion: Long,
        val x: Float, val y: Float, val z: Float, val seaLevel: Float,
    )

    /**
     * Configures the waves from [ocean] and [environment], and starts a mask rebuild for [terrain] (a game object with a
     * [TerrainComponent] and a [Transform], or null) when its inputs changed.
     */
    fun refresh(ocean: OceanComponent, terrain: GameObject?, environment: EnvironmentComponent?, executor: Executor = ForkJoinPool.commonPool()) {
        seaLevel = ocean.seaLevel
        waves.configure(ocean.waves, ocean.windDrivenWaves, environment?.windSpeed ?: 0f, environment?.windDirection ?: 0f)
        val component = terrain?.getComponent<TerrainComponent>()?.takeIf { ocean.shoreMask == ShoreMask.AUTO }
        val runtime = component?.runtime?.takeIf { it.layout != null }
        val position = terrain?.getComponent<Transform>()?.worldMatrix
        val key = if (runtime == null || position == null) null else Key(
            runtime, runtime.overview, runtime.overviewVersion, runtime.version,
            position.m30(), position.m31(), position.m32(), ocean.seaLevel,
        )
        if (key == this.key) return
        this.key = key
        build?.cancel(false)
        if (key == null) {
            build = null
            publish(null)
            return
        }
        val layout = runtime!!.layout!!
        val overview = key.overview
        val heights = runtime.heightField
        val future = CompletableFuture.supplyAsync({
            buildMask(layout, overview, { x, z -> heights?.heightAt(x, z) ?: 0f }, key.x, key.y, key.z, key.seaLevel)
        }, executor)
        build = future
        future.thenAccept { m -> if (this.key === key) publish(m) }
    }

    /** Waits for the mask being built (tests, a dedicated server's first step). */
    fun awaitMask(): OceanMask? {
        build?.join()
        return mask
    }

    /** Surface Y at world ([x], [z]) and time [t] (full waves, as physics sees them), or NaN where there is no sea. */
    fun surfaceY(x: Float, z: Float, t: Float): Float {
        val m = mask
        if (m != null && !m.isSea(x, z)) return Float.NaN
        return seaLevel + waves.heightAt(x, z, t)
    }

    /** Drops the mask and any pending build (the component was removed or the scene unloaded). */
    fun clear() {
        build?.cancel(false); build = null
        key = null
        publish(null)
    }

    private fun publish(m: OceanMask?) {
        mask = m
        maskVersion++
    }

    companion object {
        /**
         * The mask over a terrain of [layout] at world ([x], [y], [z]): at the overview's spacing (8 m), from the
         * overview when there is one (streamed terrains), else from [heightAt] (terrain-local heights).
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

        /** The scene's ocean: the first enabled [OceanComponent] under [root], with its game object; null without one. */
        fun find(root: GameObject): OceanComponent? {
            root.getComponent<OceanComponent>()?.takeIf { it.enabled }?.let { return it }
            for (child in root.children) find(child)?.let { return it }
            return null
        }

        /** The scene's first enabled terrain object (with a [Transform]), the ocean's shore; null without one. */
        fun findTerrain(root: GameObject): GameObject? {
            if (root.getComponent<TerrainComponent>()?.enabled == true && root.getComponent<Transform>() != null) return root
            for (child in root.children) findTerrain(child)?.let { return it }
            return null
        }
    }
}
