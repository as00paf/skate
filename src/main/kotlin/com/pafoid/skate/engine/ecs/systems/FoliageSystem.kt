package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FoliageLayer
import com.pafoid.skate.engine.ecs.components.FoliagePlacement
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.random.DEFAULT_RANDOM_SEED
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.vegetation.FlatSurfaceProbe
import com.pafoid.skate.engine.render.vegetation.FoliageCell
import com.pafoid.skate.engine.render.vegetation.FoliagePlacer
import com.pafoid.skate.engine.render.vegetation.HeightFieldSurfaceProbe
import com.pafoid.skate.engine.render.vegetation.SurfaceHitMode
import com.pafoid.skate.engine.render.vegetation.SurfaceHits
import com.pafoid.skate.engine.render.vegetation.SurfaceProbe
import org.joml.Vector3f
import kotlin.math.atan2

/**
 * Keeps every [FoliageComponent]'s cells placed (REN-29 §4.4): when a patch's placement inputs change (its fields,
 * position, yaw or the project seed), its cells are placed again over the next frames, at most [cellsPerUpdate] cells
 * per update over all patches; the old cells keep drawing until the new set is complete, then swap in at once. Runs
 * in edit mode and while paused, like terrain.
 *
 * Placement modes: `FLAT` stands on the entity's height; `TERRAIN` on the height field of the terrain under the patch
 * origin (placed again when that terrain is rebuilt or moves); `MESH` comes with its probe in slice 38c and places
 * nothing until then.
 */
class FoliageSystem(
    /** Overrides the surface a patch stands on (tests); null uses the placement mode's own probe. */
    private val probeFor: ((GameObject, FoliageComponent, Vector3f) -> SurfaceProbe?)? = null,
) : System(priority = ExecutionPriority.EARLY) {
    override val runsWhilePaused: Boolean get() = true

    /** Cells placed per update, over every patch. */
    var cellsPerUpdate = DEFAULT_CELLS_PER_UPDATE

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
    )

    override fun update(dt: Float) {
        placedLastUpdate = 0
        var budget = cellsPerUpdate
        val seed = randomService?.seed ?: DEFAULT_RANDOM_SEED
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
            val key = Key(
                foliage.areaSizeX, foliage.areaSizeZ, layers, foliage.placement, origin.x, origin.y, origin.z, yaw,
                seed, foliage.resolvedSeedName(), foliage.seedOffset,
                foliage.maxSlope, foliage.areaHeight, foliage.surfaceLayers, foliage.surfaces,
                terrain?.let { (t, at) -> listOf(java.lang.System.identityHashCode(t), t.runtime.version, at.x, at.y, at.z) } ?: emptyList(),
            )
            if (key == runtime.key) { runtime.pendingKey = null; return@forEach }
            val spec = spec(key)
            if (key != runtime.pendingKey) {
                runtime.pendingKey = key
                runtime.pending = ArrayDeque(FoliagePlacer.cells(spec))
                runtime.building = ArrayList()
            }
            val probe = probeFor?.invoke(go, foliage, origin) ?: probe(foliage, origin, terrain)
            if (probe == null) { runtime.publish(key, emptyList()); runtime.pendingKey = null; return@forEach }
            while (budget > 0 && runtime.pending.isNotEmpty()) {
                val (cx, cz) = runtime.pending.removeFirst()
                val cell: FoliageCell = FoliagePlacer.placeCell(spec, cx, cz, probe, hits)
                if (!cell.isEmpty) runtime.building += cell
                budget--
                placedLastUpdate++
            }
            if (runtime.pending.isEmpty()) {
                runtime.publish(key, runtime.building)
                runtime.building = ArrayList()
                runtime.pendingKey = null
            }
        }
    }

    private fun spec(k: Key) = FoliagePlacer.Spec(
        sizeX = k.sizeX.coerceIn(0f, MAX_AREA), sizeZ = k.sizeZ.coerceIn(0f, MAX_AREA),
        origin = Vector3f(k.x, k.y, k.z), yaw = k.yaw, layers = k.layers,
        projectSeed = k.seed, seedName = k.seedName, seedOffset = k.seedOffset,
        maxSlope = if (k.placement == FoliagePlacement.FLAT) 90f else k.maxSlope,
        top = if (k.placement == FoliagePlacement.TERRAIN) Float.MAX_VALUE else k.y + 1f,
        bottom = if (k.placement == FoliagePlacement.TERRAIN) -Float.MAX_VALUE else k.y - k.areaHeight.coerceAtLeast(1f),
        layerMask = k.surfaceLayers, mode = k.surfaces,
    )

    /** The placement mode's probe: flat at the patch height, or the terrain's height field; null places nothing. */
    private fun probe(foliage: FoliageComponent, origin: Vector3f, terrain: Pair<TerrainComponent, Vector3f>?): SurfaceProbe? = when (foliage.placement) {
        FoliagePlacement.FLAT -> FlatSurfaceProbe(origin.y)
        FoliagePlacement.TERRAIN -> terrain?.let { (t, at) ->
            val field = t.runtime.heightField ?: return null
            val layout = t.runtime.layout ?: return null
            HeightFieldSurfaceProbe(field, layout, at)
        }
        FoliagePlacement.MESH -> null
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

        /** Largest patch side in metres (terrain scatter covers larger areas). */
        const val MAX_AREA = 1024f
    }
}
