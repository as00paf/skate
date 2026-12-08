package com.pafoid.skate.engine.render.vegetation

import com.pafoid.skate.engine.assets.foliage.DensityMask
import com.pafoid.skate.engine.ecs.components.FoliageLayer
import com.pafoid.skate.engine.procedural.ProceduralSeeds
import com.pafoid.skate.engine.render.instancing.InstancePacking
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.SplittableRandom
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/**
 * Foliage placement (REN-29 §4.4), pure and deterministic, the same code for every placement mode: a jittered grid at
 * the layer's `minSpacing` over square cells of the patch, each grid point drawing the same random numbers in the same
 * order whatever is rejected, seeded per layer and cell (`"<seedName>/<layer>/<cx>,<cz>"`). A cell therefore places
 * the same plants alone, in any order, on any thread, and other layers or cells never shift it. Where plants stand
 * comes from a [SurfaceProbe] (flat, terrain or physics).
 */
object FoliagePlacer {

    const val DEFAULT_CELL_SIZE = 16f

    /** Grid points per cell and layer are capped: a tiny spacing widens the grid instead of exploding. */
    const val MAX_POINTS_PER_CELL = 16384

    /**
     * What to place: the patch rectangle ([sizeX] × [sizeZ] m, centred on [origin], turned by [yaw] radians around Y),
     * its layers and seed, and how surfaces are probed ([top]/[bottom] world heights of the rays).
     */
    class Spec(
        val sizeX: Float,
        val sizeZ: Float,
        val origin: Vector3f,
        val yaw: Float,
        val layers: List<FoliageLayer>,
        val projectSeed: Long,
        val seedName: String,
        val seedOffset: Int = 0,
        val maxSlope: Float = 90f,
        val top: Float = origin.y + 1f,
        val bottom: Float = origin.y - 1f,
        val layerMask: Int = -1,
        val mode: SurfaceHitMode = SurfaceHitMode.TOP,
        val cellSize: Float = DEFAULT_CELL_SIZE,
        /** Painted density per layer (REN-29 §10, null: everywhere), over the patch rectangle. */
        val masks: List<DensityMask?> = emptyList(),
    ) {
        val cellsX: Int get() = ceil(sizeX.coerceAtLeast(0f) / cellSize).toInt()
        val cellsZ: Int get() = ceil(sizeZ.coerceAtLeast(0f) / cellSize).toInt()
    }

    /** Every cell of [spec], row by row. */
    fun cells(spec: Spec): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>(spec.cellsX * spec.cellsZ)
        for (cz in 0 until spec.cellsZ) for (cx in 0 until spec.cellsX) out += cx to cz
        return out
    }

    /** Places every layer of [spec] in cell ([cx], [cz]); [hits] is scratch space (reused, so probing never allocates). */
    fun placeCell(spec: Spec, cx: Int, cz: Int, probe: SurfaceProbe, hits: SurfaceHits = SurfaceHits()): FoliageCell {
        val cell = FoliageCell(cx, cz, spec.layers.size)
        val cosY = cos(spec.yaw); val sinY = sin(spec.yaw)
        val halfX = spec.sizeX * 0.5f; val halfZ = spec.sizeZ * 0.5f
        val cellX0 = -halfX + cx * spec.cellSize
        val cellZ0 = -halfZ + cz * spec.cellSize
        val world = Matrix4f()
        val align = Quaternionf()
        val identity = Quaternionf()
        val normal = Vector3f()
        val maxSlope = spec.maxSlope.coerceIn(0f, 90f)
        for ((index, layer) in spec.layers.withIndex()) {
            if (layer.densityPer100m2 <= 0f || layer.minSpacing <= 0f) continue
            var n = floor(spec.cellSize / layer.minSpacing).toInt().coerceAtLeast(1)
            while (n * n > MAX_POINTS_PER_CELL) n--
            val step = spec.cellSize / n
            val chance = min(1f, layer.densityPer100m2 * step * step / 100f)
            val random = SplittableRandom(ProceduralSeeds.chunkSeed(spec.projectSeed, "${spec.seedName}/$index", cx, cz, spec.seedOffset))
            val target = cell.layers[index]
            val mask = spec.masks.getOrNull(index)
            for (gz in 0 until n) for (gx in 0 until n) {
                // Always the same 8 draws per grid point, in order
                val jx = next(random); val jz = next(random); val keep = next(random); val yawR = next(random)
                val scaleR = next(random); val r = next(random); val tintR = next(random); val phase = next(random)
                if (keep >= chance) continue
                val lx = cellX0 + (gx + jx) * step
                val lz = cellZ0 + (gz + jz) * step
                if (lx < -halfX || lx >= halfX || lz < -halfZ || lz >= halfZ) continue
                // The mask thins kept points with the keep draw itself (uniform in 0..chance): no extra draw, so
                // unmasked placement is unchanged and the mask is independent of the other draws
                if (mask != null && keep / chance >= mask.sample((lx + halfX) / spec.sizeX, (lz + halfZ) / spec.sizeZ)) continue
                // Patch-local to world: yaw then the patch origin
                val wx = spec.origin.x + lx * cosY + lz * sinY
                val wz = spec.origin.z - lx * sinY + lz * cosY
                probe.castDown(wx, wz, spec.top, spec.bottom, spec.layerMask, spec.mode, hits)
                for (h in 0 until hits.count) {
                    normal.set(hits.nx(h), hits.ny(h), hits.nz(h))
                    if (normal.y <= 0f) continue // a ceiling or a wall's underside
                    val slope = (acos(normal.y.coerceIn(-1f, 1f).toDouble()) * 180.0 / PI).toFloat()
                    if (slope > maxSlope) continue
                    val wy = hits.y(h)
                    val yaw = spec.yaw + ((yawR - 0.5f) * layer.yawJitter * PI / 180.0).toFloat()
                    val scale = layer.scaleMin + (layer.scaleMax - layer.scaleMin) * scaleR
                    align.identity().rotationTo(WORLD_UP, normal.normalize()).nlerp(identity, 1f - layer.alignToNormal.coerceIn(0f, 1f))
                    world.translation(wx, wy, wz).rotate(align).rotateY(yaw).scale(scale)
                    val offset = target.append(scale)
                    InstancePacking.put(world, target.data, offset, tint = tintR * 2f - 1f, random = r, windPhase = phase, lodFade = 1f)
                    cell.include(wx, wy, wz)
                }
            }
        }
        return cell
    }

    /** Every cell of [spec] (tests, small patches); [FoliageSystem][com.pafoid.skate.engine.ecs.systems.FoliageSystem] places them over frames. */
    fun placeAll(spec: Spec, probe: SurfaceProbe): List<FoliageCell> {
        val hits = SurfaceHits()
        return cells(spec).map { (cx, cz) -> placeCell(spec, cx, cz, probe, hits) }.filterNot { it.isEmpty }
    }

    private fun next(random: SplittableRandom): Float = random.nextDouble().toFloat()
}
