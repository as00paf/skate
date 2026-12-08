package com.pafoid.skate.engine.terrain.surface

import kotlin.math.floor
import kotlin.math.sqrt

/** How trails fade (REN-44 §4.2), scene-wide on `EnvironmentComponent.trailDecay`. */
enum class TrailDecay {
    /** Each surface's [SurfaceType.trailRecoverySeconds]: sand fills in, snow keeps its tracks. */
    SURFACE,
    /** Nothing fades. */
    NEVER,
    /** Every trail fades in [TrailStore.FAST_RECOVERY_SECONDS] (arcade games). */
    FAST,
}

/** What made a stamp: [SurfaceDeform.PRINT] surfaces take feet and bodies only, [SurfaceDeform.TRAIL] surfaces everything. */
enum class TrailStampKind { WHEEL, FOOT, BODY }

/** The surface at a terrain-local point, for the texels a stamp covers. */
fun interface TrailSurfaceLookup {
    fun surfaceAtLocal(lx: Float, lz: Float): SurfaceType
}

/**
 * A 4 m × 4 m trail tile at 5 cm (REN-44 §4.2): depth per texel (16-bit, in [TrailStore.DEPTH_UNIT]s) and the surface
 * it was pressed into (index + 1 in [SurfaceTypes.ALL], 0 = untouched). Texel (i, j) covers terrain-local
 * `[(tx·80 + i)·5 cm, +5 cm)` on X, the same on Z with [tz] and j.
 */
class TrailTile internal constructor(val tx: Int, val tz: Int) {
    internal val depth = CharArray(TrailStore.TILE_TEXELS * TrailStore.TILE_TEXELS)
    internal val surface = ByteArray(TrailStore.TILE_TEXELS * TrailStore.TILE_TEXELS)

    /** Game time of the last stamp that touched this tile. */
    var lastStamp = 0f
        internal set
    internal var lastDecay = 0f

    /** [TrailStore.revision] of this tile's last change. */
    var revision = 0L
        internal set

    val key: Long get() = TrailStore.tileKey(tx, tz)

    /** Depth in metres of texel ([i], [j]). */
    fun depthAt(i: Int, j: Int): Float = depth[j * TrailStore.TILE_TEXELS + i].code * TrailStore.DEPTH_UNIT

    /** The surface texel ([i], [j]) was pressed into; null when untouched. */
    fun surfaceAt(i: Int, j: Int): SurfaceType? {
        val s = surface[j * TrailStore.TILE_TEXELS + i].toInt() and 255
        return SurfaceTypes.byCode(s)
    }
}

/**
 * The trails of one terrain (REN-44 §4.2, human Q2): the CPU source of truth, independent of chunk residency (a chunk
 * unloading or reloading never touches it) and cleared only when the world changes. Sparse 4 m tiles exist only where
 * something pressed the ground. Stamps (wheels, feet, bodies) are max-blended discs or capsules, accepted only by
 * deformable surfaces; [decay] fades them by surface in game time; [enforceBudget] caps memory. The renderer's
 * deformation field is an upload cache of this store, following [revision] ([changesSince]). Main thread; terrain-local
 * metres throughout.
 */
class TrailStore(
    /** Memory cap (REN-44 §4.2 `trailBudgetMB`), independent of quality settings. */
    var budgetBytes: Long = DEFAULT_BUDGET_BYTES,
    private val report: (String) -> Unit = {},
) {
    private val tiles = HashMap<Long, TrailTile>()
    /** Every tile, for round-robin decay. */
    private val order = ArrayList<TrailTile>()
    private var cursor = 0

    /** Removed tiles and the revision they went at, for [changesSince]; pruned by forcing a full refresh. */
    private val removedKeys = ArrayList<Long>()
    private val removedAt = ArrayList<Long>()

    /** Bumped on every change (stamp, decay, drop, clear). */
    var revision = 0L
        private set

    /** Consumers that saw an older revision than this must refresh everything ([clear], pruned removals). */
    var resetRevision = 0L
        private set

    private var capLogged = false
    private var lastStampX = 0f
    private var lastStampZ = 0f
    private var cachedTile: TrailTile? = null

    val tileCount: Int get() = order.size

    /** Memory used by the tiles. */
    val bytes: Long get() = order.size.toLong() * TILE_BYTES

    fun tile(tx: Int, tz: Int): TrailTile? = tiles[tileKey(tx, tz)]

    fun forEachTile(action: (TrailTile) -> Unit) { for (t in order) action(t) }

    /** Depth in metres at terrain-local ([lx], [lz]) (nearest texel); 0 where nothing pressed the ground. */
    fun depthAt(lx: Float, lz: Float): Float {
        val gx = floor(lx / TEXEL).toInt()
        val gz = floor(lz / TEXEL).toInt()
        val t = tiles[tileKey(Math.floorDiv(gx, TILE_TEXELS), Math.floorDiv(gz, TILE_TEXELS))] ?: return 0f
        return t.depthAt(Math.floorMod(gx, TILE_TEXELS), Math.floorMod(gz, TILE_TEXELS))
    }

    /** The surface the texel at terrain-local ([lx], [lz]) was pressed into; null when untouched. */
    fun surfaceAt(lx: Float, lz: Float): SurfaceType? {
        val gx = floor(lx / TEXEL).toInt()
        val gz = floor(lz / TEXEL).toInt()
        val t = tiles[tileKey(Math.floorDiv(gx, TILE_TEXELS), Math.floorDiv(gz, TILE_TEXELS))] ?: return null
        return t.surfaceAt(Math.floorMod(gx, TILE_TEXELS), Math.floorMod(gz, TILE_TEXELS))
    }

    /**
     * Presses a capsule from ([ax], [az]) to ([bx], [bz]) of [radius] (a disc when both ends meet) into the ground at
     * game time [time]: each texel sinks to `strength × sinkDepth × (1 − (d / radius)²)` of the surface [surfaces]
     * gives there, if deeper than it already is. Surfaces that do not deform, or take only prints ([SurfaceDeform.PRINT])
     * for a [TrailStampKind.WHEEL], are left alone. Returns true when any texel changed. Allocates only new tiles.
     */
    fun stamp(
        ax: Float, az: Float, bx: Float, bz: Float, radius: Float, strength: Float, kind: TrailStampKind, time: Float,
        surfaces: TrailSurfaceLookup,
    ): Boolean {
        if (!(radius > 0f) || !(strength > 0f) || !ax.isFinite() || !az.isFinite() || !bx.isFinite() || !bz.isFinite()) return false
        val s = strength.coerceAtMost(1f)
        val gx0 = floor((minOf(ax, bx) - radius) / TEXEL).toInt()
        val gx1 = floor((maxOf(ax, bx) + radius) / TEXEL).toInt()
        val gz0 = floor((minOf(az, bz) - radius) / TEXEL).toInt()
        val gz1 = floor((maxOf(az, bz) + radius) / TEXEL).toInt()
        val abx = bx - ax
        val abz = bz - az
        val len2 = abx * abx + abz * abz
        val r2 = radius * radius
        var changed = false
        cachedTile = null
        for (gz in gz0..gz1) for (gx in gx0..gx1) {
            val px = (gx + 0.5f) * TEXEL
            val pz = (gz + 0.5f) * TEXEL
            // Distance to the segment
            val t = if (len2 > 0f) (((px - ax) * abx + (pz - az) * abz) / len2).coerceIn(0f, 1f) else 0f
            val dx = px - (ax + abx * t)
            val dz = pz - (az + abz * t)
            val d2 = dx * dx + dz * dz
            if (d2 >= r2) continue
            val surface = surfaces.surfaceAtLocal(px, pz)
            if (!accepts(surface, kind) || surface.sinkDepth <= 0f) continue
            val metres = s * surface.sinkDepth.coerceAtMost(MAX_DEPTH) * (1f - d2 / r2)
            val units = (metres / DEPTH_UNIT).toInt().coerceIn(0, MAX_UNITS)
            if (units == 0) continue
            val tile = tileFor(gx, gz, time)
            val p = Math.floorMod(gz, TILE_TEXELS) * TILE_TEXELS + Math.floorMod(gx, TILE_TEXELS)
            if (tile.depth[p].code >= units) continue
            tile.depth[p] = units.toChar()
            tile.surface[p] = SurfaceTypes.code(surface).toByte()
            touch(tile)
            tile.lastStamp = time
            changed = true
        }
        cachedTile = null
        if (changed) { lastStampX = (ax + bx) * 0.5f; lastStampZ = (az + bz) * 0.5f }
        return changed
    }

    /** The tile holding global texel ([gx], [gz]), created when a stamp first writes into it. */
    private fun tileFor(gx: Int, gz: Int, time: Float): TrailTile {
        val tx = Math.floorDiv(gx, TILE_TEXELS)
        val tz = Math.floorDiv(gz, TILE_TEXELS)
        cachedTile?.let { if (it.tx == tx && it.tz == tz) return it }
        val key = tileKey(tx, tz)
        val tile = tiles.getOrPut(key) { TrailTile(tx, tz).also { it.lastDecay = time; order += it } }
        cachedTile = tile
        return tile
    }

    /**
     * Fades up to [maxTiles] tiles (round-robin) to game time [time] under [mode]: each texel loses
     * `elapsed × sinkDepth / recovery` of its depth, recovery from its surface (or [FAST_RECOVERY_SECONDS]); a tile is
     * revisited after [DECAY_INTERVAL] seconds at the earliest, and deleted once flat. Returns the tiles visited.
     */
    fun decay(time: Float, mode: TrailDecay, maxTiles: Int): Int {
        if (mode == TrailDecay.NEVER || order.isEmpty()) return 0
        var visited = 0
        var steps = minOf(maxTiles, order.size)
        while (steps-- > 0 && order.isNotEmpty()) {
            if (cursor >= order.size) cursor = 0
            val tile = order[cursor]
            val elapsed = time - tile.lastDecay
            if (elapsed < 0f) { tile.lastDecay = time; cursor++; continue }
            if (elapsed < DECAY_INTERVAL) { cursor++; continue }
            tile.lastDecay = time
            visited++
            var any = false
            var changed = false
            for (p in tile.depth.indices) {
                val d = tile.depth[p].code
                if (d == 0) continue
                val surface = SurfaceTypes.byCode(tile.surface[p].toInt() and 255) ?: SurfaceTypes.DEFAULT
                val recovery = if (mode == TrailDecay.FAST) FAST_RECOVERY_SECONDS else surface.trailRecoverySeconds
                if (!recovery.isFinite() || recovery <= 0f) { any = true; continue }
                // Rounded, not floored, so frequent small steps do not stall the fade
                val remove = (elapsed * surface.sinkDepth / recovery / DEPTH_UNIT + 0.5f).toInt()
                if (remove == 0) { any = true; continue }
                val left = (d - remove).coerceAtLeast(0)
                tile.depth[p] = left.toChar()
                changed = true
                if (left > 0) any = true else tile.surface[p] = 0
            }
            if (!any) remove(tile) else { if (changed) touch(tile); cursor++ }
        }
        return visited
    }

    /**
     * Keeps [bytes] under [budgetBytes]: drops the least recently stamped tiles first, those farther than
     * [NEAR_FOCUS_METRES] from every focus (terrain-local x, z pairs in [foci], plus the last stamp) before any near
     * one. Logs once per store (until [clear]). Returns the tiles dropped. Allocates only when over budget.
     */
    fun enforceBudget(foci: FloatArray = EMPTY, focusCount: Int = foci.size / 2): Int {
        if (bytes <= budgetBytes) return 0
        fun near(t: TrailTile): Boolean {
            val cx = (t.tx + 0.5f) * TILE_METRES
            val cz = (t.tz + 0.5f) * TILE_METRES
            val limit = NEAR_FOCUS_METRES * NEAR_FOCUS_METRES
            if (sq(cx - lastStampX, cz - lastStampZ) <= limit) return true
            for (f in 0 until focusCount) if (sq(cx - foci[2 * f], cz - foci[2 * f + 1]) <= limit) return true
            return false
        }
        fun distance(t: TrailTile): Float {
            val cx = (t.tx + 0.5f) * TILE_METRES
            val cz = (t.tz + 0.5f) * TILE_METRES
            var best = sq(cx - lastStampX, cz - lastStampZ)
            for (f in 0 until focusCount) best = minOf(best, sq(cx - foci[2 * f], cz - foci[2 * f + 1]))
            return sqrt(best)
        }
        val candidates = order.sortedWith(compareBy<TrailTile>({ near(it) }, { it.lastStamp }, { -distance(it) }))
        var dropped = 0
        for (t in candidates) {
            if (bytes <= budgetBytes) break
            remove(t)
            dropped++
        }
        if (dropped > 0 && !capLogged) {
            capLogged = true
            report("Trails: the ${budgetBytes / (1024 * 1024)} MB trail budget is full; dropping the oldest trails far from the player ($dropped tiles now)")
        }
        return dropped
    }

    /**
     * Flattens every trail texel in [surface] (fresh snowfall, REN-65): tiles left flat are deleted, the others marked
     * changed. Returns the texels cleared.
     */
    fun clearSurface(surface: SurfaceType): Int {
        val code = SurfaceTypes.code(surface)
        if (code == 0) return 0
        var cleared = 0
        var i = 0
        while (i < order.size) {
            val tile = order[i]
            var any = false
            var changed = false
            for (p in tile.depth.indices) {
                if (tile.depth[p].code == 0) continue
                if ((tile.surface[p].toInt() and 255) == code) {
                    tile.depth[p] = 0.toChar(); tile.surface[p] = 0
                    changed = true; cleared++
                } else any = true
            }
            if (!any) remove(tile) else { if (changed) touch(tile); i++ }
        }
        cachedTile = null
        return cleared
    }

    /** Forgets every trail (the world changed: a reseed or recipe edit). */
    fun clear() {
        tiles.clear(); order.clear(); cursor = 0; cachedTile = null
        removedKeys.clear(); removedAt.clear()
        revision++
        resetRevision = revision
        capLogged = false
    }

    /**
     * Replaces every trail with [restored] (a loaded save, [TrailStateService.restore]). Consumers such as the
     * deformation field see a reset and refresh everything.
     */
    internal fun restore(restored: List<TrailTile>) {
        clear()
        for (t in restored) {
            tiles.remove(t.key)?.let(order::remove)
            tiles[t.key] = t
            order += t
            touch(t)
        }
        cachedTile = null
    }

    /**
     * Tiles changed and keys of tiles removed after revision [since], into [changed] and [removed]. False when the
     * consumer must refresh everything instead (it saw a revision before the last [clear] or pruned removals).
     */
    fun changesSince(since: Long, changed: MutableList<TrailTile>, removed: MutableList<Long>): Boolean {
        changed.clear(); removed.clear()
        if (since < resetRevision) return false
        if (since >= revision) return true
        for (t in order) if (t.revision > since) changed += t
        for (k in removedAt.indices) if (removedAt[k] > since) removed += removedKeys[k]
        return true
    }

    private fun touch(tile: TrailTile) {
        revision++
        tile.revision = revision
    }

    private fun remove(tile: TrailTile) {
        tiles.remove(tile.key)
        val i = order.indexOf(tile)
        if (i >= 0) {
            order.removeAt(i)
            if (i < cursor) cursor--
        }
        revision++
        if (removedKeys.size >= MAX_REMOVED_KEPT) {
            // Consumers that fell this far behind refresh everything
            removedKeys.clear(); removedAt.clear()
            resetRevision = revision
        }
        removedKeys += tile.key; removedAt += revision
    }

    private fun accepts(surface: SurfaceType, kind: TrailStampKind): Boolean = when (surface.deform) {
        SurfaceDeform.NONE -> false
        SurfaceDeform.PRINT -> kind != TrailStampKind.WHEEL
        SurfaceDeform.TRAIL -> true
    }

    private fun sq(x: Float, z: Float) = x * x + z * z

    companion object {
        /** Texel size of trails and of the deformation field. */
        const val TEXEL = 0.05f
        const val TILE_TEXELS = 80
        const val TILE_METRES = TILE_TEXELS * TEXEL

        /** Deepest trail stored (and the deformation field's range). */
        const val MAX_DEPTH = 0.25f
        const val MAX_UNITS = 65535
        const val DEPTH_UNIT = MAX_DEPTH / MAX_UNITS

        /** Bytes per tile: 16-bit depth and 8-bit surface per texel, plus the object. */
        const val TILE_BYTES = TILE_TEXELS * TILE_TEXELS * 3L + 64L
        const val DEFAULT_BUDGET_BYTES = 16L * 1024 * 1024

        const val FAST_RECOVERY_SECONDS = 10f

        /** A tile fades at most this often (larger steps keep the 16-bit fade exact). */
        const val DECAY_INTERVAL = 0.5f

        /** Tiles this close to a focus are dropped only after every far one. */
        const val NEAR_FOCUS_METRES = 64f

        private const val MAX_REMOVED_KEPT = 4096
        private val EMPTY = FloatArray(0)

        fun tileKey(tx: Int, tz: Int): Long = (tx.toLong() shl 32) or (tz.toLong() and 0xffffffffL)
    }
}
