package com.pafoid.skate.engine.terrain

import com.pafoid.skate.engine.terrain.scatter.ScatterFingerprint
import com.pafoid.skate.engine.terrain.scatter.ScatterStateStore
import com.pafoid.skate.engine.terrain.surface.TrailStore
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.CompletableFuture

/**
 * [ensureBuilt] rebuilds when anything the heights depend on changed ([TerrainKey]); without streaming every chunk is
 * resident. [version] increases on every rebuild or edit, so meshes, colliders and scatter refresh.
 */
class TerrainRuntime {
    var key: TerrainKey? = null
        private set
    var generator: TerrainGenerator? = null
        private set
    var layout: TerrainLayout? = null
        private set
    private var grid: Array<TerrainChunkData?> = emptyArray()
    private var overviewBuild: CompletableFuture<TerrainOverview>? = null

    /** Baked by the renderer from the splat weights and layer colours; null before. */
    @Volatile var macro: TerrainMacro? = null

    /** Also bumped by [markEdited]. */
    var version = 0L
        private set

    /** In (cz, cx) order. */
    val chunks: List<TerrainChunkData> get() = grid.filterNotNull()

    fun chunk(cx: Int, cz: Int): TerrainChunkData? {
        val l = layout ?: return null
        return if (l.isValidChunk(cx, cz)) grid[cz * l.chunksPerSide + cx] else null
    }

    /** Falls back to the overview, else the generator, else 0. */
    val heightField: HeightField?
        get() {
            val l = layout ?: return null
            val g = generator
            return ChunkedHeightField(l, ::chunk) { x, z -> overview?.heightAt(x, z) ?: g?.heightAt(x, z) ?: 0f }
        }

    /** True when a `TerrainStreamer` puts and removes chunks instead of all being built. */
    var streamed = false
        private set

    /** The whole terrain at 8 m, built on workers for streamed terrains; null until ready. */
    @Volatile
    var overview: TerrainOverview? = null

    /** Never evicted: unsaved edits. */
    val pinned: MutableSet<Int> = Collections.synchronizedSet(HashSet())

    /**
     * Destroyed, taken, moved and changed items, kept across chunk unloads and saved with the game. Cleared when the
     * world changes.
     */
    val scatterState = ScatterStateStore()

    /** By owner. */
    private val scatterCaptures = IdentityHashMap<Any, () -> Unit>()

    /** Null removes it. Main thread. */
    fun setScatterCapture(owner: Any, hook: (() -> Unit)?) {
        if (hook == null) scatterCaptures.remove(owner) else scatterCaptures[owner] = hook
    }

    /**
     * Records what gameplay changed on still-spawned scatter entities, otherwise captured only when their chunk
     * unloads, so a save made now keeps them. Main thread.
     */
    fun captureScatter() = scatterCaptures.values.toList().forEach { it() }

    /** Kept across chunk unloads like [scatterState], cleared with it when the world changes. */
    val trails = TrailStore()

    /** Respawn timers; advanced by `TerrainSystem` while the scene runs. */
    var stateTime = 0f

    /**
     * Chunks in some focus's physics ring, by index; null when not streamed (every chunk counts). Published by the
     * streamer each update; colliders and scatter entities follow it.
     */
    @Volatile
    var physicsRing: BooleanArray? = null

    /** Its collider is in the physics world; bodies over a chunk without one freeze. */
    @Volatile
    var colliderPresent: BooleanArray = BooleanArray(0)

    /** Always, when not streamed. */
    fun isPhysicsChunk(cx: Int, cz: Int): Boolean {
        val l = layout ?: return false
        if (!l.isValidChunk(cx, cz)) return false
        return physicsRing?.get(cz * l.chunksPerSide + cx) ?: true
    }

    /** Sculpted or painted since the terrain was built. */
    val edited: MutableSet<Int> = Collections.synchronizedSet(HashSet())

    /** The editor warns before a reroll would leave them behind. */
    val hasEdits: Boolean get() = edited.isNotEmpty()

    /** Edited chunks were refreshed into it, so far tiles and the macro redo. */
    var overviewVersion = 0L
        private set

    /**
     * Drops records whose items no longer match the placement (a changed rule or ground) and lets expired `DESTROYED`
     * items respawn (`TAKEN` ones never do).
     */
    fun applyScatterState(chunk: TerrainChunkData) {
        val g = generator ?: return
        val store = scatterState
        if (store.delta(chunk.cx, chunk.cz) == null) return
        val entries = g.scatterEntries
        val fingerprints = HashMap<String, Long>()
        for (e in entries) fingerprints[e.rule.id] = ScatterFingerprint.of(g.projectSeed, g.seedName, g.seedOffset, e.rule, chunk)
        store.validate(chunk.cx, chunk.cz, fingerprints) { ruleId, ordinal ->
            chunk.scatter.firstOrNull { entries.getOrNull(it.rule)?.rule?.id == ruleId && it.key == ordinal }?.let { floatArrayOf(it.x, it.z) }
        }
        store.expire(chunk.cx, chunk.cz, stateTime) { ruleId -> entries.firstOrNull { it.rule.id == ruleId }?.rule?.respawnAfterSeconds ?: 0f }
    }

    /** Replaces any at its position. */
    fun putChunk(chunk: TerrainChunkData) {
        val l = layout ?: return
        if (!l.isValidChunk(chunk.cx, chunk.cz)) return
        grid[chunk.cz * l.chunksPerSide + chunk.cx] = chunk
        applyScatterState(chunk)
        version++
    }

    fun removeChunk(cx: Int, cz: Int): TerrainChunkData? {
        val l = layout ?: return null
        if (!l.isValidChunk(cx, cz)) return null
        val index = cz * l.chunksPerSide + cx
        val old = grid[index] ?: return null
        grid[index] = null
        version++
        return old
    }

    /** Tests, loading screens; null when not streamed. */
    fun awaitOverview(): TerrainOverview? = overviewBuild?.join()?.takeIf { overview === it }

    private class Prepared(
        val key: TerrainKey,
        val generator: TerrainGenerator,
        val chunks: CompletableFuture<List<TerrainChunkData>>,
    )

    private var prepared: Prepared? = null

    /**
     * Starts building the chunks of [key] on workers, for the [ensureBuilt] that follows. A streamed terrain has
     * nothing to prepare.
     */
    fun prepare(key: TerrainKey) {
        if (key.streamed || key == this.key) return
        val g = key.generator()
        prepared = Prepared(key, g, CompletableFuture.supplyAsync { TerrainChunkBuilder.buildAll(g) })
    }

    /**
     * Returns true when it rebuilt. Another world (a runtime reseed, a recipe or rule edit in Play) forgets the
     * remembered items. A streamed terrain gets its chunks from a `TerrainStreamer`; only the overview is built here.
     */
    fun ensureBuilt(key: TerrainKey, parallel: Boolean = true): Boolean {
        if (key == this.key) return false
        val ready = prepared?.takeIf { it.key == key }
        prepared = null
        val l = key.layout()
        val g = ready?.generator ?: key.generator(l)
        grid = arrayOfNulls(l.chunkCount)
        streamed = key.streamed
        overview = null
        physicsRing = null
        colliderPresent = BooleanArray(l.chunkCount)
        edited.clear(); pinned.clear()
        val previous = this.key
        if (previous != null && worldOf(previous) != worldOf(key)) { scatterState.clear(); trails.clear() }
        layout = l
        generator = g
        this.key = key
        if (key.streamed) {
            overviewBuild?.cancel(true)
            overviewBuild = CompletableFuture.supplyAsync { TerrainOverview.build(g, parallel = parallel) }
                .thenApply { o -> if (this.generator === g) overview = o; o }
        } else {
            val chunks = ready?.let { runCatching { it.chunks.join() }.getOrNull() }
                ?: TerrainChunkBuilder.buildAll(g, parallel)
            for (c in chunks) grid[c.cz * l.chunksPerSide + c.cx] = c
            for (c in grid) if (c != null) applyScatterState(c)
        }
        version++
        return true
    }

    /**
     * Recomputes the edited chunks' splat, biomes and scatter after heights changed in place; chunks carry their own
     * dirty flag for the GPU. The overview (far field, far queries) follows incrementally.
     */
    fun markEdited() {
        val g = generator
        val l = layout
        val o = overview
        for (c in chunks) if (c.dirty) {
            if (g != null) TerrainChunkBuilder.refreshDerived(g, c)
            if (l != null) edited += c.cz * l.chunksPerSide + c.cx
            o?.refresh(c)
        }
        if (o != null) overviewVersion++
        version++
    }

    /**
     * The reroll warning's "discard": rebuilds from the recipe on the next `ensureBuilt`. Only drops the in-memory
     * edits.
     */
    fun discardEdits() {
        edited.clear(); pinned.clear()
        key = null
        version++
    }

    /** Not streaming or rendering settings. */
    private fun worldOf(k: TerrainKey) = k.copy(streamed = false)

    fun clear() {
        overviewBuild?.cancel(true); overviewBuild = null; overview = null
        key = null; generator = null; layout = null; grid = emptyArray(); streamed = false; pinned.clear(); edited.clear()
        physicsRing = null
        version++
    }
}

/** A different key means a rebuild. */
data class TerrainKey(
    val size: Float,
    val spacing: Float,
    val chunkQuads: Int,
    val heightScale: Float,
    val recipe: TerrainRecipe,
    val stamps: List<TerrainStamp>,
    val projectSeed: Long,
    val seedName: String,
    val seedOffset: Int,
    val biomes: List<Biome> = emptyList(),
    val climate: BiomeClimate = BiomeClimate(),
    val biomeSource: BiomeSource = BiomeSource.PROCEDURAL,
    val streamed: Boolean = false,
) {
    fun layout() = TerrainLayout(size, spacing, chunkQuads)

    fun generator(layout: TerrainLayout = layout()) = TerrainGenerator(
        recipe, stamps, layout, heightScale, projectSeed, seedName, seedOffset, biomes, climate, biomeSource,
    )
}
