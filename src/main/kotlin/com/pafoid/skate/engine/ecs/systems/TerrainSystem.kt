package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.terrain.TerrainAssets
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.StreamingFocus
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.random.DEFAULT_RANDOM_SEED
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.terrain.TerrainKey
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.terrain.surface.TrailDecay
import com.pafoid.skate.engine.ui.UIButtonComponent

/**
 * Rebuilds a terrain whose settings, stamps or project seed changed, early in the frame before physics and rendering
 * read it. Runs while paused, so edits in a paused Play session still show.
 */
class TerrainSystem(
    /** Once per settings change. */
    private val report: (String) -> Unit = {},
    /** Debounce for an already built terrain. */
    private val debounceSeconds: Float = TERRAIN_DEBOUNCE_SECONDS,
) : System(priority = ExecutionPriority.EARLY) {
    override val runsWhilePaused: Boolean get() = true

    private val terrains = query(TerrainComponent::class)
    private val buttons = query(UIButtonComponent::class)
    private val focusEntities = query(StreamingFocus::class)
    private var foci = FloatArray(8)

    /** For tests and stats. */
    var rebuilt = 0
        private set

    private class Pending(var key: TerrainKey, var age: Float)

    private val pending = java.util.IdentityHashMap<TerrainComponent, Pending>()
    private val failed = java.util.IdentityHashMap<TerrainComponent, TerrainKey>()

    override fun update(dt: Float) {
        rebuilt = 0
        val seed = randomService?.seed ?: DEFAULT_RANDOM_SEED
        TerrainAssets.poll() // AST-36: hot reload of `.skterrain` assets (editor; throttled)
        val running = scene.isRunning
        val freshSnow = freshSnowfall(dt, running)
        terrains.forEach { go ->
            val terrain = go.getComponent<TerrainComponent>() ?: return@forEach
            if (running) terrain.runtime.stateTime += dt // scatter respawn timers and trail decay run in game time
            if (!terrain.enabled) {
                // Frees the GPU slots and colliders too
                if (terrain.runtime.key != null) terrain.runtime.clear()
                pending.remove(terrain)
                return@forEach
            }
            // The asset's document, then its saved chunks
            TerrainAssets.beforeBuild(terrain)
            val key = terrain.key(seed)
            val built = if (key == terrain.runtime.key || key == failed[terrain]) false else if (ready(terrain, key, dt)) build(terrain, key) else false
            if (built) rebuilt++
            TerrainAssets.afterBuild(terrain, built)
            if (freshSnow) terrain.runtime.trails.clearSurface(SurfaceTypes[SurfaceTypes.SNOW.id])
            if (running) updateTrails(go, terrain)
            bindRerollButton(go, terrain)
        }
    }

    private var lastSnowCover = Float.NaN
    private var snowfallPending = false
    private var sinceSnowfallClear = Float.POSITIVE_INFINITY

    /** For tests and stats. */
    var snowfallClears = 0
        private set

    /** A newly loaded scene's first update only records the snow cover: no clear pending. */
    override fun init(scene: Scene) {
        super.init(scene)
        lastSnowCover = Float.NaN
        snowfallPending = false
        sinceSnowfallClear = Float.POSITIVE_INFINITY
    }

    /**
     * The scene's snow cover rose during Play and [EnvironmentComponent.freshSnowResetsTrails] is on. While the cover
     * keeps rising, the clear (a scan of every trail tile) runs at most every [FRESH_SNOW_CLEAR_INTERVAL] s, and once
     * more after. Outside Play the cover is only recorded, so starting Play with a cover raised in edit mode is no
     * snowfall. The cover is compared clamped to 0..1; a disabled environment reads as 0.
     */
    private fun freshSnowfall(dt: Float, running: Boolean): Boolean {
        val env = scene.getComponent<EnvironmentComponent>()?.takeIf { it.enabled }
        val cover = (env?.snowCover ?: 0f).coerceIn(0f, 1f)
        val last = lastSnowCover
        lastSnowCover = cover
        if (sinceSnowfallClear.isFinite()) sinceSnowfallClear += dt
        if (!running || env == null || !env.freshSnowResetsTrails) { snowfallPending = false; return false }
        if (!last.isNaN() && cover > last) snowfallPending = true
        if (!snowfallPending || sinceSnowfallClear < FRESH_SNOW_CLEAR_INTERVAL) return false
        snowfallPending = false
        sinceSnowfallClear = 0f
        snowfallClears++
        return true
    }

    /** Farthest from the streaming focuses first when over budget. */
    private fun updateTrails(go: GameObject, terrain: TerrainComponent) {
        val trails = terrain.runtime.trails
        if (trails.tileCount == 0) return
        val mode = scene.getComponent<EnvironmentComponent>()?.trailDecay ?: TrailDecay.SURFACE
        trails.decay(terrain.runtime.stateTime, mode, TRAIL_DECAY_TILES_PER_UPDATE)
        if (trails.bytes <= trails.budgetBytes) return
        val origin = go.getComponent<Transform>()?.worldMatrix
        var n = 0
        focusEntities.forEach { f ->
            val m = f.getComponent<Transform>()?.worldMatrix ?: return@forEach
            if (2 * n + 2 > foci.size) foci = foci.copyOf(foci.size * 2)
            foci[2 * n] = m.m30() - (origin?.m30() ?: 0f)
            foci[2 * n + 1] = m.m32() - (origin?.m32() ?: 0f)
            n++
        }
        trails.enforceBudget(foci, n)
    }

    /** Looks the terrain up again on click: the component may have been replaced since binding. */
    private fun bindRerollButton(owner: GameObject, terrain: TerrainComponent) {
        val name = terrain.rerollButton.takeIf { it.isNotEmpty() } ?: return
        buttons.forEach { go ->
            if (go.name != name) return@forEach
            val button = go.getComponent<UIButtonComponent>() ?: return@forEach
            if (button.onClick == null) button.onClick = { owner.getComponent<TerrainComponent>()?.reroll() }
        }
    }

    /** A built terrain waits until its settings stop changing, so dragging a slider rebuilds once at the end. */
    private fun ready(terrain: TerrainComponent, key: TerrainKey, dt: Float): Boolean {
        if (terrain.runtime.key == null) return true
        val p = pending[terrain]
        if (p == null || p.key != key) { pending[terrain] = Pending(key, 0f); return debounceSeconds <= 0f }
        p.age += dt
        return p.age >= debounceSeconds
    }

    private fun build(terrain: TerrainComponent, key: TerrainKey): Boolean {
        pending.remove(terrain)
        val hadState = terrain.runtime.scatterState.chunkCount > 0
        return try {
            terrain.runtime.ensureBuilt(key).also {
                failed.remove(terrain)
                if (hadState && terrain.runtime.scatterState.chunkCount == 0) {
                    report("Terrain '${terrain.gameObject?.name}': the world changed, remembered scatter state was cleared")
                }
            }
        } catch (e: Exception) {
            // Never throw out of the system manager every frame: report once, retry when the settings change
            failed[terrain] = key
            report("Terrain '${terrain.gameObject?.name}' could not be built: ${e.message}")
            false
        }
    }
}

const val TERRAIN_DEBOUNCE_SECONDS = 0.25f

/** Round-robin. */
const val TRAIL_DECAY_TILES_PER_UPDATE = 16

/** Seconds. */
const val FRESH_SNOW_CLEAR_INTERVAL = 0.5f
