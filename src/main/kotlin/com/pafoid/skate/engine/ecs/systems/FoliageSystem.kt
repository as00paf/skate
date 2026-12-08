package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.foliage.DensityMask
import com.pafoid.skate.engine.assets.foliage.FoliageMasks
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FoliageLayer
import com.pafoid.skate.engine.ecs.components.FoliagePlacement
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.random.DEFAULT_RANDOM_SEED
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.render.vegetation.FlatSurfaceProbe
import com.pafoid.skate.engine.render.vegetation.FoliageCacheStore
import com.pafoid.skate.engine.render.vegetation.FoliageCell
import com.pafoid.skate.engine.render.vegetation.FoliagePlacementCache
import com.pafoid.skate.engine.render.vegetation.FoliagePlacer
import com.pafoid.skate.engine.render.vegetation.FoliageRuntime
import com.pafoid.skate.engine.render.vegetation.HeightFieldSurfaceProbe
import com.pafoid.skate.engine.render.vegetation.PhysicsSurfaceProbe
import com.pafoid.skate.engine.render.vegetation.SurfaceHitMode
import com.pafoid.skate.engine.render.vegetation.SurfaceHits
import com.pafoid.skate.engine.render.vegetation.SurfaceProbe
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.atan2

/**
 * Keeps every [FoliageComponent]'s cells placed (REN-29 §4.4): when a patch's placement inputs change (its fields,
 * position, yaw or the project seed), its cells are placed again over the next frames, at most [cellsPerUpdate] cells
 * per update over all patches; the old cells keep drawing until the new set is complete, then swap in at once. Runs
 * in edit mode and while paused, like terrain.
 *
 * Placement modes: `FLAT` stands on the entity's height; `TERRAIN` on the height field of the terrain under the patch
 * origin (placed again when that terrain is rebuilt or moves); `MESH` on the static colliders in the area box
 * (REN-29 §4.6), through [physicsQueries]:
 * - **Bake:** on the main thread, [meshBudgetNanos] per update (at least one cell).
 * - **Surface signature:** the GUID, world transform, body and colliders of every static object overlapping the area
 *   box are part of the key, so moving or editing one bakes again.
 * - **Rebake after edits:** a changed key must hold for [REBAKE_DELAY] seconds first, so nothing bakes during a drag.
 *   [FoliageRuntime.rebakeRequested] bakes at once.
 * - **Cache:** with a [cacheStore], a bake is saved (`<scene>.foliage/<guid>/placement.bin`) and the first placement
 *   loads it instead of raycasting when its key hash matches. A missing or stale cache while the scene runs is baked
 *   again under the same budget, with one warning.
 */
class FoliageSystem(
    /** Overrides the surface a patch stands on (tests); null uses the placement mode's own probe. */
    private val probeFor: ((GameObject, FoliageComponent, Vector3f) -> SurfaceProbe?)? = null,
    /** The physics world `MESH` patches stand on; null places nothing for them. */
    private val physicsQueries: () -> ScenePhysicsQueries? = { null },
    private val warn: (String) -> Unit = { LOG.warning(it) },
    private val nanoTime: () -> Long = java.lang.System::nanoTime,
    /** Where the scene's sidecars (density masks, placement caches) are read: project files or the pack. */
    private val assetPaths: () -> AssetPaths? = { null },
) : System(priority = ExecutionPriority.EARLY) {
    override val runsWhilePaused: Boolean get() = true

    /** Cells placed per update, over every `FLAT` and `TERRAIN` patch. */
    var cellsPerUpdate = DEFAULT_CELLS_PER_UPDATE

    /** Main-thread time per update for `MESH` bakes, over every patch (at least one cell is placed). */
    var meshBudgetNanos = DEFAULT_MESH_BUDGET_NANOS

    /**
     * The loaded scene's file (project-relative or absolute, or its pack path), set by whoever loads it (editor,
     * game). With [assetPaths] it locates the scene's sidecar folder `<scene>.foliage/<entity guid>/` (AST-65): the
     * layers' density masks `<layer>.png` and, unless [cacheStore] is set, the `MESH` placement caches.
     */
    var scenePath: String? = null
        set(value) { if (field != value) { field = value; masks.clear() } }

    /** Where `MESH` placement caches are read and written; null uses the scene's sidecar folder ([scenePath]). */
    var cacheStore: FoliageCacheStore? = null

    private class MaskEntry(val mask: DensityMask?, val hash: Long, val checkedAt: Float)

    /** Density masks by sidecar path; in edit mode they are read again every [MASK_RECHECK] seconds (painting). */
    private val masks = HashMap<String, MaskEntry>()

    /** Reads every density mask again on the next update (after a paint stroke). */
    fun invalidateMasks() = masks.clear()

    /** Seconds of updates, for the rebake delay. */
    private var clock = 0f

    private val patches = query(FoliageComponent::class, Transform::class)
    private val terrains = query(TerrainComponent::class, Transform::class)
    private val hits = SurfaceHits()
    private val origin = Vector3f()

    /** Cells placed by the last [update] (tests, stats). */
    var placedLastUpdate = 0
        private set

    /** What a patch's placement depends on: a change replaces its cells. */
    private data class Key(
        val sizeX: Float, val sizeZ: Float, val layers: List<FoliageLayer>, val placement: FoliagePlacement,
        val x: Float, val y: Float, val z: Float, val yaw: Float,
        val seed: Long, val seedName: String, val seedOffset: Int,
        val maxSlope: Float, val areaHeight: Float, val surfaceLayers: Int, val surfaces: SurfaceHitMode,
        /** What the surface below depends on (the terrain, its build and position). */
        val surface: List<Any?>,
        /** Per layer, a hash of its density mask (0: none). */
        val masks: List<Long> = emptyList(),
    ) {
        var maskData: List<DensityMask?> = emptyList()
    }

    override fun update(dt: Float) {
        placedLastUpdate = 0
        clock += dt
        var budget = cellsPerUpdate
        val deadline = nanoTime() + meshBudgetNanos
        var meshPlaced = 0
        val seed = randomService?.seed ?: DEFAULT_RANDOM_SEED
        val queries = physicsQueries()
        patches.forEach { go ->
            val foliage = go.getComponent<FoliageComponent>() ?: return@forEach
            val transform = go.getComponent<Transform>() ?: return@forEach
            val runtime = foliage.runtime
            if (!foliage.enabled) { runtime.clear(); return@forEach }
            val m = transform.worldMatrix
            m.getTranslation(origin)
            val yaw = atan2(m.m20(), m.m00())
            val layers = foliage.effectiveLayers().map { it.copy() }
            val terrain = if (foliage.placement == FoliagePlacement.TERRAIN) terrainUnder(origin) else null
            val mesh = foliage.placement == FoliagePlacement.MESH
            val maskEntries = layerMasks(go, layers.size)
            val key = Key(
                foliage.areaSizeX, foliage.areaSizeZ, layers, foliage.placement, origin.x, origin.y, origin.z, yaw,
                seed, foliage.resolvedSeedName(), foliage.seedOffset,
                foliage.maxSlope, foliage.areaHeight, foliage.surfaceLayers, foliage.surfaces,
                when {
                    terrain != null -> terrain.let { (t, at) -> listOf(java.lang.System.identityHashCode(t), t.runtime.version, at.x, at.y, at.z) }
                    mesh && queries != null -> listOf(surfaceSignature(queries, foliage, origin, yaw))
                    else -> emptyList()
                },
                maskEntries.map { it.hash },
            ).also { k -> k.maskData = maskEntries.map { it.mask } }
            if (key == runtime.key && !runtime.rebakeRequested) { runtime.pendingKey = null; runtime.candidateKey = null; return@forEach }
            if (mesh && queries != null && !meshReady(go, runtime, key)) return@forEach
            val spec = spec(key)
            if (key != runtime.pendingKey) {
                runtime.pendingKey = key
                runtime.pending = ArrayDeque(FoliagePlacer.cells(spec))
                runtime.building = ArrayList()
            }
            val probe = probeFor?.invoke(go, foliage, origin) ?: probe(foliage, origin, terrain, queries)
            if (probe == null) { runtime.publish(key, emptyList()); runtime.pendingKey = null; return@forEach }
            while (runtime.pending.isNotEmpty() && (if (mesh) meshPlaced == 0 || nanoTime() < deadline else budget > 0)) {
                val (cx, cz) = runtime.pending.removeFirst()
                val cell: FoliageCell = FoliagePlacer.placeCell(spec, cx, cz, probe, hits)
                if (!cell.isEmpty) runtime.building += cell
                if (mesh) meshPlaced++ else budget--
                placedLastUpdate++
            }
            if (runtime.pending.isEmpty()) {
                val cells = runtime.building
                runtime.publish(key, cells)
                runtime.building = ArrayList()
                runtime.pendingKey = null
                runtime.candidateKey = null
                runtime.rebakeRequested = false
                if (mesh) save(go, key, cells)
            }
        }
    }

    /**
     * Whether a `MESH` patch may bake for [key] now. Its first placement loads the cache when it matches (and then
     * returns false); after that, a changed key waits [REBAKE_DELAY] seconds without changing. A requested rebake goes
     * at once.
     */
    private fun meshReady(go: GameObject, runtime: FoliageRuntime, key: Key): Boolean {
        if (runtime.rebakeRequested || key == runtime.pendingKey) return true
        if (runtime.key == null) {
            val store = store() ?: return true
            if (runtime.candidateKey == key) return true // the cache was tried for this key
            runtime.candidateKey = key
            val cells = FoliagePlacementCache.decode(runCatching { store.read(go.guid) }.getOrNull(), keyHash(key))
            if (cells != null) { runtime.publish(key, cells); runtime.pendingKey = null; runtime.candidateKey = null; return false }
            if (scene.isRunning && !runtime.warnedCache) {
                runtime.warnedCache = true
                warn("Foliage '${go.name}': placement cache missing or out of date; baking it now (save the scene in the editor to keep it)")
            }
            return true
        }
        if (key != runtime.candidateKey) { runtime.candidateKey = key; runtime.candidateSince = clock; return false }
        return clock - runtime.candidateSince >= REBAKE_DELAY
    }

    private fun save(go: GameObject, key: Key, cells: List<FoliageCell>) {
        val store = store() ?: return
        runCatching { store.write(go.guid, FoliagePlacementCache.encode(cells, keyHash(key))) }
            .onFailure { warn("Foliage '${go.name}': could not save the placement cache: ${it.message}") }
    }

    /** Stable over runs and machines (no identity or enum hash codes): the data class text of [key]. */
    private fun keyHash(key: Key): Long = FoliagePlacementCache.hash(key.toString())

    /**
     * What a `MESH` patch's surface depends on: every static object overlapping its area box, by GUID, world
     * transform, body type and colliders. Stable over runs, so it is part of the cache key.
     */
    private fun surfaceSignature(queries: ScenePhysicsQueries, foliage: FoliageComponent, origin: Vector3f, yaw: Float): Long {
        val top = origin.y + 1f
        val bottom = origin.y - foliage.areaHeight.coerceAtLeast(1f)
        val half = Vector3f(foliage.areaSizeX.coerceIn(0.01f, MAX_AREA) / 2f, (top - bottom) / 2f, foliage.areaSizeZ.coerceIn(0.01f, MAX_AREA) / 2f)
        val found = queries.overlap(ColliderShape.Box(half), Vector3f(origin.x, (top + bottom) / 2f, origin.z), Quaternionf().rotationY(yaw), foliage.surfaceLayers)
        if (found.isEmpty()) return 0L
        val text = StringBuilder()
        val matrix = FloatArray(16)
        for (surface in found.filter { PhysicsSurfaceProbe.isStaticSurface(it) }.sortedBy { it.guid }) {
            text.append(surface.guid).append('|')
            surface.getComponent<Transform>()?.worldMatrix?.get(matrix)?.forEach { text.append(it).append(',') }
            surface.getComponent<RigidBody3D>()?.let { text.append(it.bodyType.name).append(it.mass) }
            for (c in surface.components) if (c is Collider3D) text.append(c::class.simpleName).append(c.hashCode())
            text.append(';')
        }
        return FoliagePlacementCache.hash(text.toString())
    }

    private fun spec(k: Key) = FoliagePlacer.Spec(
        sizeX = k.sizeX.coerceIn(0f, MAX_AREA), sizeZ = k.sizeZ.coerceIn(0f, MAX_AREA),
        origin = Vector3f(k.x, k.y, k.z), yaw = k.yaw, layers = k.layers,
        projectSeed = k.seed, seedName = k.seedName, seedOffset = k.seedOffset,
        maxSlope = if (k.placement == FoliagePlacement.FLAT) 90f else k.maxSlope,
        top = if (k.placement == FoliagePlacement.TERRAIN) Float.MAX_VALUE else k.y + 1f,
        bottom = if (k.placement == FoliagePlacement.TERRAIN) -Float.MAX_VALUE else k.y - k.areaHeight.coerceAtLeast(1f),
        layerMask = k.surfaceLayers, mode = k.surfaces, masks = k.maskData,
    )

    private val noMask = MaskEntry(null, 0L, 0f)

    /** The density mask entries of [go]'s layers (none without a scene path). */
    private fun layerMasks(go: GameObject, count: Int): List<MaskEntry> {
        val scenePath = scenePath ?: return List(count) { noMask }
        val paths = assetPaths() ?: return List(count) { noMask }
        return List(count) { layer ->
            val path = FoliageMasks.maskPath(scenePath, go.guid, layer)
            val cached = masks[path]
            if (cached != null && (scene.isRunning || clock - cached.checkedAt < MASK_RECHECK)) return@List cached
            val bytes = runCatching { paths.readBytes(path) }.getOrNull()
            val hash = bytes?.let { FoliagePlacementCache.hash(it) } ?: 0L
            val entry = if (cached != null && cached.hash == hash) MaskEntry(cached.mask, hash, clock)
                else MaskEntry(bytes?.let(FoliageMasks::decode), hash, clock)
            masks[path] = entry
            entry
        }
    }

    /** The placement cache store: [cacheStore], else the scene's sidecar folder. */
    private fun store(): FoliageCacheStore? = cacheStore ?: scenePath?.let { sp -> assetPaths()?.let { FoliageCacheStore.sidecar(it, sp) } }

    /** The placement mode's probe: flat, the terrain's height field, or the physics world; null places nothing. */
    private fun probe(foliage: FoliageComponent, origin: Vector3f, terrain: Pair<TerrainComponent, Vector3f>?, queries: ScenePhysicsQueries?): SurfaceProbe? = when (foliage.placement) {
        FoliagePlacement.FLAT -> FlatSurfaceProbe(origin.y)
        FoliagePlacement.TERRAIN -> terrain?.let { (t, at) ->
            val field = t.runtime.heightField ?: return null
            val layout = t.runtime.layout ?: return null
            HeightFieldSurfaceProbe(field, layout, at)
        }
        FoliagePlacement.MESH -> queries?.let { PhysicsSurfaceProbe(it) }
    }

    /** The first enabled, built terrain whose square contains [origin] on XZ, with its position. */
    private fun terrainUnder(origin: Vector3f): Pair<TerrainComponent, Vector3f>? {
        var found: Pair<TerrainComponent, Vector3f>? = null
        terrains.forEach { go ->
            if (found != null) return@forEach
            val t = go.getComponent<TerrainComponent>()?.takeIf { it.enabled } ?: return@forEach
            val layout = t.runtime.layout ?: return@forEach
            val at = go.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: return@forEach
            if (layout.contains(origin.x - at.x, origin.z - at.z)) found = t to at
        }
        return found
    }

    companion object {
        const val DEFAULT_CELLS_PER_UPDATE = 16

        /** 2 ms of `MESH` baking per update (REN-29 §4.6). */
        const val DEFAULT_MESH_BUDGET_NANOS = 2_000_000L

        /** Seconds a `MESH` patch's inputs must stay unchanged before it bakes again. */
        const val REBAKE_DELAY = 0.5f

        /** Seconds between rereads of a density mask in edit mode. */
        const val MASK_RECHECK = 1f

        private val LOG = java.util.logging.Logger.getLogger(FoliageSystem::class.java.name)

        /** Largest patch side in metres (terrain scatter covers larger areas). */
        const val MAX_AREA = 1024f
    }
}
