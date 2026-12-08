package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FoliageLayer
import com.pafoid.skate.engine.ecs.components.FoliagePlacement
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.random.DEFAULT_RANDOM_SEED
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.vegetation.FlatSurfaceProbe
import com.pafoid.skate.engine.render.vegetation.FoliageCell
import com.pafoid.skate.engine.render.vegetation.FoliagePlacer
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
 * Placement modes: `FLAT` stands on the entity's height. `TERRAIN` and `MESH` come with their probes in later
 * slices of REN-38 ([probeFor] returns null for them until then, and they place nothing).
 */
class FoliageSystem(
    /** The surface a patch stands on; null places nothing. */
    private val probeFor: (GameObject, FoliageComponent, Vector3f) -> SurfaceProbe? = ::defaultProbe,
) : System(priority = ExecutionPriority.EARLY) {
    override val runsWhilePaused: Boolean get() = true

    /** Cells placed per update, over every patch. */
    var cellsPerUpdate = DEFAULT_CELLS_PER_UPDATE

    private val patches = query(FoliageComponent::class, Transform::class)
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
            val key = Key(
                foliage.areaSizeX, foliage.areaSizeZ, layers, foliage.placement, origin.x, origin.y, origin.z, yaw,
                seed, foliage.resolvedSeedName(), foliage.seedOffset,
                foliage.maxSlope, foliage.areaHeight, foliage.surfaceLayers, foliage.surfaces,
            )
            if (key == runtime.key) { runtime.pendingKey = null; return@forEach }
            val spec = spec(key)
            if (key != runtime.pendingKey) {
                runtime.pendingKey = key
                runtime.pending = ArrayDeque(FoliagePlacer.cells(spec))
                runtime.building = ArrayList()
            }
            val probe = probeFor(go, foliage, origin)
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
        top = k.y + 1f, bottom = k.y - k.areaHeight.coerceAtLeast(1f),
        layerMask = k.surfaceLayers, mode = k.surfaces,
    )

    companion object {
        const val DEFAULT_CELLS_PER_UPDATE = 16

        /** Largest patch side in metres (terrain scatter covers larger areas). */
        const val MAX_AREA = 1024f

        fun defaultProbe(go: GameObject, foliage: FoliageComponent, origin: Vector3f): SurfaceProbe? = when (foliage.placement) {
            FoliagePlacement.FLAT -> FlatSurfaceProbe(origin.y)
            FoliagePlacement.TERRAIN, FoliagePlacement.MESH -> null
        }
    }
}
