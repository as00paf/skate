package com.pafoid.skate.engine.terrain.surface

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainLayer
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.environment.WaterQueries
import com.pafoid.skate.engine.environment.WaterSample
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.terrain.TerrainChunkData
import com.pafoid.skate.engine.terrain.TerrainRuntime
import com.pafoid.skate.engine.terrain.TerrainWeights
import kotlin.math.acos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The two strongest surfaces at a point and their weights (summing to 1), for audio cross-fades at borders. */
class SurfaceBlend {
    var first: SurfaceType = SurfaceTypes.DEFAULT
    var firstWeight = 1f
    /** Same as [first] with weight 0 when only one surface is there. */
    var second: SurfaceType = SurfaceTypes.DEFAULT
    var secondWeight = 0f
}

/**
 * Which [SurfaceType] is where (REN-44 §3.2–3.3), for physics, the skater, audio and particles. Terrain gives the
 * surface of the **dominant splat layer** at the nearest sample (the layer the shader blends towards, so gameplay never
 * flickers on the height-blended border); water above the ground wins; a chunk that is not resident falls back to the
 * layer weights of the overview heights and the biome rules. A mesh gives its material's surface.
 *
 * Call [refresh] once per fixed step (after `WaterQueries.refresh`), then query. Queries do not allocate. Main thread.
 */
class SurfaceQueries {
    /** One terrain as of the last [refresh]: its runtime, world origin and the surface of each layer. */
    private class TerrainSource {
        var runtime: TerrainRuntime? = null
        var x = 0f
        var y = 0f
        var z = 0f
        val surfaces = Array(TerrainWeights.LAYERS) { SurfaceTypes.DEFAULT }
        var biomeWeights = FloatArray(0)
        /** The surface snow cover lays on this terrain: its snow layer's, else the built-in snow. */
        var snow: SurfaceType = SurfaceTypes.SNOW
        var heightScale = 0f

        fun set(runtime: TerrainRuntime, layers: List<TerrainLayer>, x: Float, y: Float, z: Float) {
            this.runtime = runtime
            this.x = x; this.y = y; this.z = z
            for (l in 0 until TerrainWeights.LAYERS) surfaces[l] = layers.getOrNull(l)?.surfaceType(l) ?: SurfaceTypes.forLayerRole(l)
            snow = surfaces.firstOrNull { it.id == SurfaceTypes.SNOW.id } ?: SurfaceTypes[SurfaceTypes.SNOW.id]
            heightScale = runtime.key?.heightScale ?: 0f
            val biomes = runtime.generator?.biomes?.size ?: 0
            if (biomeWeights.size != biomes) biomeWeights = FloatArray(biomes)
        }
    }

    private val sources = ArrayList<TerrainSource>()
    private var count = 0
    private var water: WaterQueries? = null
    private var time = 0f

    private val waterSample = WaterSample()
    private val layerWeights = FloatArray(TerrainWeights.LAYERS)
    private val cornerWeights = FloatArray(TerrainWeights.LAYERS)
    private val climate = FloatArray(2)
    private val blendSurfaces = Array(TerrainWeights.LAYERS) { SurfaceTypes.DEFAULT }
    private val blendWeights = FloatArray(TerrainWeights.LAYERS)

    /** Number of terrains found by the last [refresh] or [addTerrain]. */
    val terrainCount: Int get() = count

    /**
     * The scene's global snow cover (REN-65, `EnvironmentComponent.snowCover`), read by [refresh] from the scene the
     * terrains are in; set it after [refresh] or [addTerrain] to override. 0: no snow.
     */
    var snowCover = 0f

    /**
     * Rebuilds the terrain list from [terrains] (entities with an enabled [TerrainComponent] and a [Transform]) and
     * remembers [water] (already refreshed) and the time [t] for its waves.
     */
    fun refresh(terrains: Iterable<GameObject>, water: WaterQueries?, t: Float) {
        clear(water, t)
        var envRead = false
        for (go in terrains) {
            if (!envRead) { envRead = true; snowCover = sceneSnowCover(go) }
            val terrain = go.getComponent<TerrainComponent>()?.takeIf { it.enabled } ?: continue
            val transform = go.getComponent<Transform>()?.takeIf { it.enabled } ?: continue
            val m = transform.worldMatrix
            addTerrain(terrain.runtime, terrain.effectiveLayers(), m.m30(), m.m31(), m.m32())
        }
    }

    /** Forgets every terrain; [water] and [t] as in [refresh]. */
    fun clear(water: WaterQueries? = null, t: Float = 0f) {
        count = 0
        snowCover = 0f
        this.water = water
        time = t
    }

    /** Adds a terrain whose local origin is at world ([x], [y], [z]) (what [refresh] does per entity). */
    fun addTerrain(runtime: TerrainRuntime, layers: List<TerrainLayer>, x: Float, y: Float, z: Float) {
        if (runtime.layout == null) return
        if (count == sources.size) sources += TerrainSource()
        sources[count++].set(runtime, layers, x, y, z)
    }

    /** The surface at world ([x], [z]): water above the ground, else the terrain's dominant layer, else [SurfaceTypes.DEFAULT]. */
    fun surfaceAt(x: Float, z: Float): SurfaceType {
        val src = terrainAt(x, z)
        if (src == null) return if (waterAbove(x, z, -Float.MAX_VALUE)) SurfaceTypes[SurfaceTypes.WATER.id] else SurfaceTypes.DEFAULT
        val lx = x - src.x
        val lz = z - src.z
        val ground = groundY(src, lx, lz)
        if (waterAbove(x, z, ground)) return SurfaceTypes[SurfaceTypes.WATER.id]
        if (snowAt(src, lx, lz, ground) >= SnowCover.SURFACE_THRESHOLD) return src.snow
        return src.surfaces[dominantLayer(src, lx, lz)]
    }

    /** The snow cover's weight at local ([lx], [lz]) of [src], whose ground there is at world [ground]. */
    private fun snowAt(src: TerrainSource, lx: Float, lz: Float, ground: Float): Float {
        if (!(snowCover > 0f)) return 0f
        val runtime = src.runtime!!
        val e = chunkAt(runtime, lx, lz)?.spacing ?: runtime.overview?.spacing ?: runtime.layout!!.spacing
        val dx = groundY(src, lx + e, lz) - groundY(src, lx - e, lz)
        val dz = groundY(src, lx, lz + e) - groundY(src, lx, lz - e)
        val ny = 2f * e / sqrt(dx * dx + 4f * e * e + dz * dz)
        return SnowCover.weight(snowCover, ground - src.y, src.heightScale, ny)
    }

    /**
     * The surface a physics hit touched: a mesh's material surface (the component's material, else its first part's),
     * the terrain under the point, or water above the point.
     */
    fun surfaceOf(hit: PhysicsHit): SurfaceType {
        val go = hit.gameObject
        if (go == null || go.getComponent<TerrainComponent>() != null) return surfaceAt(hit.point.x, hit.point.z)
        if (waterAbove(hit.point.x, hit.point.z, hit.point.y)) return SurfaceTypes[SurfaceTypes.WATER.id]
        return surfaceOfMesh(go)
    }

    /** Fills [out] with the two strongest surfaces at world ([x], [z]), bilinear between samples; weights sum to 1. */
    fun blendAt(x: Float, z: Float, out: SurfaceBlend): SurfaceBlend {
        val src = terrainAt(x, z)
        val ground = if (src == null) -Float.MAX_VALUE else groundY(src, x - src.x, z - src.z)
        val single = when {
            waterAbove(x, z, ground) -> SurfaceTypes[SurfaceTypes.WATER.id]
            src == null -> SurfaceTypes.DEFAULT
            else -> null
        }
        if (single != null || src == null) {
            val s = single ?: SurfaceTypes.DEFAULT
            out.first = s; out.firstWeight = 1f; out.second = s; out.secondWeight = 0f
            return out
        }
        weightsAt(src, x - src.x, z - src.z, layerWeights)
        // Snow cover lies over the layers: they keep (1 - snow) of their weight
        val snow = snowAt(src, x - src.x, z - src.z, ground)
        var n = 0
        if (snow > 0f) { blendSurfaces[0] = src.snow; blendWeights[0] = snow; n = 1 }
        for (l in 0 until TerrainWeights.LAYERS) {
            val w = layerWeights[l] * (1f - snow)
            if (w <= 0f) continue
            val s = src.surfaces[l]
            var k = 0
            while (k < n && blendSurfaces[k] !== s) k++
            if (k == n) { blendSurfaces[n] = s; blendWeights[n] = 0f; n++ }
            blendWeights[k] += w
        }
        var a = -1; var b = -1
        for (k in 0 until n) {
            if (a < 0 || blendWeights[k] > blendWeights[a]) { b = a; a = k } else if (b < 0 || blendWeights[k] > blendWeights[b]) b = k
        }
        if (a < 0) {
            out.first = src.surfaces[0]; out.firstWeight = 1f; out.second = out.first; out.secondWeight = 0f
            return out
        }
        val wa = blendWeights[a]
        val wb = if (b >= 0) blendWeights[b] else 0f
        out.first = blendSurfaces[a]
        out.second = if (b >= 0) blendSurfaces[b] else out.first
        out.firstWeight = wa / (wa + wb)
        out.secondWeight = 1f - out.firstWeight
        return out
    }

    /** The terrain whose stamp is being applied (for [stampLookup]). */
    private var stamping: TerrainSource? = null
    private val stampLookup = TrailSurfaceLookup { lx, lz ->
        val s = stamping!!
        surfaceAt(lx + s.x, lz + s.z)
    }

    /**
     * Presses a capsule from world ([ax], [az]) to ([bx], [bz]) of [radius] into the terrain under its middle (REN-44
     * §4.2): the stamp writers' entry point (wheel contacts each fixed step, foot plants, bail contacts). [strength] is
     * the fraction of each surface's sink depth (1 = a full footprint); only deformable surfaces take it, and water
     * above the ground never does. Uses the terrain's game time. Returns true when the ground changed.
     */
    fun stamp(ax: Float, az: Float, bx: Float, bz: Float, radius: Float, strength: Float, kind: TrailStampKind): Boolean {
        val src = terrainAt((ax + bx) * 0.5f, (az + bz) * 0.5f) ?: return false
        val runtime = src.runtime!!
        stamping = src
        try {
            return runtime.trails.stamp(ax - src.x, az - src.z, bx - src.x, bz - src.z, radius, strength, kind, runtime.stateTime, stampLookup)
        } finally {
            stamping = null
        }
    }

    /** A disc stamp at world ([x], [z]); see the capsule [stamp]. */
    fun stamp(x: Float, z: Float, radius: Float, strength: Float, kind: TrailStampKind): Boolean = stamp(x, z, x, z, radius, strength, kind)

    private fun terrainAt(x: Float, z: Float): TerrainSource? {
        for (k in 0 until count) {
            val s = sources[k]
            val layout = s.runtime?.layout ?: continue
            if (layout.contains(x - s.x, z - s.z)) return s
        }
        return null
    }

    private fun waterAbove(x: Float, z: Float, groundY: Float): Boolean {
        val w = water ?: return false
        return w.sample(x, z, time, waterSample) && waterSample.surfaceY > groundY
    }

    /** World Y of the ground at local ([lx], [lz]): resident chunks, else the overview, else the generator. */
    private fun groundY(src: TerrainSource, lx: Float, lz: Float): Float {
        val runtime = src.runtime!!
        val chunk = chunkAt(runtime, lx, lz)
        val local = if (chunk != null) chunk.height(sampleIndex(lx - chunk.cornerX, chunk), sampleIndex(lz - chunk.cornerZ, chunk)) else farHeight(runtime, lx, lz)
        return src.y + local
    }

    private fun chunkAt(runtime: TerrainRuntime, lx: Float, lz: Float): TerrainChunkData? {
        val layout = runtime.layout ?: return null
        return runtime.chunk(layout.chunkX(lx), layout.chunkZ(lz))
    }

    private fun sampleIndex(offset: Float, chunk: TerrainChunkData): Int = (offset / chunk.spacing).roundToInt().coerceIn(0, chunk.chunkQuads)

    /** The strongest layer at the nearest sample (ties keep the lower layer, as the shader does). */
    private fun dominantLayer(src: TerrainSource, lx: Float, lz: Float): Int {
        val runtime = src.runtime!!
        val chunk = chunkAt(runtime, lx, lz)
        val splat = chunk?.splat
        if (chunk != null && splat != null) {
            val n = chunk.chunkQuads + 1
            val o = (sampleIndex(lz - chunk.cornerZ, chunk) * n + sampleIndex(lx - chunk.cornerX, chunk)) * TerrainWeights.LAYERS
            var best = 0
            for (l in 1 until TerrainWeights.LAYERS) if ((splat[o + l].toInt() and 255) > (splat[o + best].toInt() and 255)) best = l
            return best
        }
        if (chunk != null) return 0
        farWeights(src, lx, lz, layerWeights)
        return strongest(layerWeights)
    }

    /** Layer weights at local ([lx], [lz]): bilinear over the chunk's splat, or the far fallback. */
    private fun weightsAt(src: TerrainSource, lx: Float, lz: Float, out: FloatArray) {
        val runtime = src.runtime!!
        val chunk = chunkAt(runtime, lx, lz)
        val splat = chunk?.splat
        if (chunk == null) { farWeights(src, lx, lz, out); return }
        if (splat == null) { out.fill(0f); out[0] = 1f; return }
        val q = chunk.chunkQuads
        val fx = ((lx - chunk.cornerX) / chunk.spacing).coerceIn(0f, q.toFloat())
        val fz = ((lz - chunk.cornerZ) / chunk.spacing).coerceIn(0f, q.toFloat())
        val i = floor(fx).toInt().coerceAtMost(q - 1)
        val j = floor(fz).toInt().coerceAtMost(q - 1)
        val u = fx - i
        val v = fz - j
        out.fill(0f)
        val n = q + 1
        for (dj in 0..1) for (di in 0..1) {
            val w = (if (di == 0) 1f - u else u) * (if (dj == 0) 1f - v else v)
            if (w <= 0f) continue
            TerrainWeights.unpack(splat, ((j + dj) * n + i + di) * TerrainWeights.LAYERS, cornerWeights)
            for (l in 0 until TerrainWeights.LAYERS) out[l] += cornerWeights[l] * w
        }
    }

    /** Layer weights from the overview (or generator) height and slope and the biome rules: no chunk needed. */
    private fun farWeights(src: TerrainSource, lx: Float, lz: Float, out: FloatArray) {
        val runtime = src.runtime!!
        val generator = runtime.generator
        val map = generator?.biomeMap
        if (generator == null || map == null) { out.fill(0f); out[0] = 1f; return }
        val e = runtime.overview?.spacing ?: runtime.layout!!.spacing
        val h = farHeight(runtime, lx, lz)
        val dx = farHeight(runtime, lx + e, lz) - farHeight(runtime, lx - e, lz)
        val dz = farHeight(runtime, lx, lz + e) - farHeight(runtime, lx, lz - e)
        val ny = 2f * e / sqrt(dx * dx + 4f * e * e + dz * dz)
        val slope = Math.toDegrees(acos(ny.coerceIn(-1f, 1f).toDouble())).toFloat()
        map.climateAt(lx, lz, h, climate)
        map.weightsForClimate(climate[0], climate[1], src.biomeWeights)
        TerrainWeights.layerWeights(generator.biomes, src.biomeWeights, h, slope, out)
    }

    private fun farHeight(runtime: TerrainRuntime, lx: Float, lz: Float): Float =
        runtime.overview?.heightAt(lx, lz) ?: runtime.generator?.heightAt(lx, lz) ?: 0f

    private fun strongest(weights: FloatArray): Int {
        var best = 0
        for (l in 1 until weights.size) if (weights[l] > weights[best]) best = l
        return best
    }

    companion object {
        /** The snow cover of the scene [go] is in (its root's enabled [EnvironmentComponent]), else 0. */
        fun sceneSnowCover(go: GameObject): Float {
            var root = go
            while (true) root = root.parent ?: break
            return root.getComponent<EnvironmentComponent>()?.takeIf { it.enabled }?.snowCover ?: 0f
        }

        /** The surface of a mesh entity: its override material, else its model's first part material, else the default. */
        fun surfaceOfMesh(go: GameObject): SurfaceType {
            val render = go.getComponent<RenderComponent>() ?: return SurfaceTypes.DEFAULT
            val material = render.material ?: render.model?.mesh?.firstOrNull()?.material ?: return SurfaceTypes.DEFAULT
            return SurfaceTypes[material.surface]
        }
    }
}

/**
 * Border hysteresis for one moving body (REN-44 §3.2): the reported surface only changes once a different surface has
 * been under it for [travel] metres, so grip and sounds do not flicker along a sand/rock border.
 */
class SurfaceTracker(private val travel: Float = DEFAULT_TRAVEL) {
    /** The surface reported by the last [update]; null before the first. */
    var current: SurfaceType? = null
        private set
    private var candidate: SurfaceType? = null
    private var startX = 0f
    private var startZ = 0f

    /** Feeds the [sampled] surface at world ([x], [z]) and returns the stable one. */
    fun update(sampled: SurfaceType, x: Float, z: Float): SurfaceType {
        val now = current
        if (now == null || sampled === now) {
            current = sampled
            candidate = null
            return sampled
        }
        if (sampled !== candidate) {
            candidate = sampled
            startX = x; startZ = z
        }
        val dx = x - startX
        val dz = z - startZ
        if (dx * dx + dz * dz >= travel * travel) {
            current = sampled
            candidate = null
            return sampled
        }
        return now
    }

    fun reset() {
        current = null
        candidate = null
    }

    companion object {
        const val DEFAULT_TRAVEL = 0.2f
    }
}
