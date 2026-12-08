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
 * Keeps every [TerrainComponent]'s chunks built (REN-28 task 3): early in the frame, before physics and rendering read
 * them, it rebuilds a terrain whose settings, stamps or the project seed changed. Runs while paused (edits in a paused
 * Play session still show). Streaming (REN-28 phase D) replaces "all chunks" with the rings around the focus.
 */
class TerrainSystem(
    /** Reports a terrain that could not be built (once per settings change). */
    private val report: (String) -> Unit = {},
    /** Seconds the settings of an already built terrain must stay unchanged before it is rebuilt. */
    private val debounceSeconds: Float = TERRAIN_DEBOUNCE_SECONDS,
) : System(priority = ExecutionPriority.EARLY) {
    override val runsWhilePaused: Boolean get() = true

    private val terrains = query(TerrainComponent::class)
    private val buttons = query(UIButtonComponent::class)
    private val focusEntities = query(StreamingFocus::class)
    private var foci = FloatArray(8)

    /** Terrains rebuilt by the last [update] (tests, stats). */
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
        val freshSnow = freshSnowfall() && running // recorded in edit mode too, so starting Play is no snowfall
        terrains.forEach { go ->
            val terrain = go.getComponent<TerrainComponent>() ?: return@forEach
            if (running) terrain.runtime.stateTime += dt // scatter respawn timers and trail decay run in game time
            if (!terrain.enabled) {
                // A disabled terrain frees its chunks (and with them the GPU slots and colliders); enabling rebuilds
                if (terrain.runtime.key != null) terrain.runtime.clear()
                pending.remove(terrain)
                return@forEach
            }
            // AST-36: the asset's document, then its saved chunks (DATA, or sculpted chunks of a procedural terrain).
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

    /** A newly loaded scene starts a new snow cover history: its first update only records the cover (ECS-46). */
    override fun init(scene: Scene) {
        super.init(scene)
        lastSnowCover = Float.NaN
    }

    /**
     * True when the scene's snow cover rose since the last update and [EnvironmentComponent.freshSnowResetsTrails] is
     * on (REN-65): snow trails are then cleared (in Play only, see [update]). The first update only records the cover.
     * The cover is compared as drawn (0..1), so a script pushing it past 1 is no snowfall.
     */
    private fun freshSnowfall(): Boolean {
        val env = scene.getComponent<EnvironmentComponent>()?.takeIf { it.enabled }
        val cover = (env?.snowCover ?: 0f).coerceIn(0f, 1f)
        val last = lastSnowCover
        lastSnowCover = cover
        return env != null && env.freshSnowResetsTrails && !last.isNaN() && cover > last
    }

    /**
     * Fades a few trail tiles of [terrain] in game time (REN-44 §4.2, under the scene's [EnvironmentComponent.trailDecay])
     * and keeps its trails within their memory budget, farthest from the streaming focuses first.
     */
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

    /**
     * Binds the button named by [TerrainComponent.rerollButton] (if unbound) to [TerrainComponent.reroll] (REN-66), the
     * way EnvironmentSystem binds its fog cycle button. The click looks the terrain up on its entity again, so it acts
     * on the component in place then (it may be replaced after binding, e.g. re-added in the inspector).
     */
    private fun bindRerollButton(owner: GameObject, terrain: TerrainComponent) {
        val name = terrain.rerollButton.takeIf { it.isNotEmpty() } ?: return
        buttons.forEach { go ->
            if (go.name != name) return@forEach
            val button = go.getComponent<UIButtonComponent>() ?: return@forEach
            if (button.onClick == null) button.onClick = { owner.getComponent<TerrainComponent>()?.reroll() }
        }
    }

    /**
     * A first build happens at once; a terrain that is already built waits until its settings stop changing for
     * [debounceSeconds], so dragging a slider in the inspector rebuilds once at the end instead of every frame.
     */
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

/** Trail tiles faded per terrain per update (round-robin; each tile at most every `TrailStore.DECAY_INTERVAL`). */
const val TRAIL_DECAY_TILES_PER_UPDATE = 16
