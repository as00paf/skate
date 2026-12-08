package com.pafoid.skate.engine.render.terrain.deform

import com.pafoid.skate.engine.terrain.surface.TrailStore
import com.pafoid.skate.engine.terrain.surface.TrailTile
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.floor

/** One terrain's trails as the field sees them this frame: its store and the world position of its local origin. */
class TrailSource(var store: TrailStore, var originX: Float, var originZ: Float)

/**
 * The camera-centred deformation clipmap (REN-44 §4.1): [size]² texels of [TrailStore.TEXEL] around the camera,
 * holding trail depth (R8, 0..[TrailStore.MAX_DEPTH]) for the terrain shader. It is only an upload cache of the
 * [TrailStore]s, never read back.
 *
 * **Toroidal addressing:** world texel (gx, gz) lives at texture texel (gx mod [size], gz mod [size]), so the texture
 * repeats and the shader samples at `world / (size · texel)` without an offset. When the camera moves more than [step]
 * texels from the window's centre, the window moves by whole texels and only the newly exposed strips are filled from
 * the stores; changed and removed tiles ([TrailStore.changesSince]) are patched where they overlap the window. A
 * store that was cleared, a terrain that moved, or a terrain that went away refreshes the whole window.
 *
 * Pure logic: texels reach the GPU through [Target]. Main thread.
 */
class DeformationField(
    val size: Int = DEFAULT_SIZE,
    private val target: Target,
    val step: Int = DEFAULT_STEP,
) {
    /** Receives texel rows: [width] × [height] bytes at texture texel ([x], [y]), row stride [stride] in [data]. */
    fun interface Target {
        fun write(x: Int, y: Int, width: Int, height: Int, data: ByteArray, offset: Int, stride: Int)
    }

    /** World texel index of the window's first column and row; valid once [update] ran. */
    var windowX = 0
        private set
    var windowZ = 0
        private set
    var valid = false
        private set

    /** World metres of the window: (min x, min z); its side is [size] × [TrailStore.TEXEL]. */
    val minX: Float get() = windowX * TrailStore.TEXEL
    val minZ: Float get() = windowZ * TrailStore.TEXEL
    val sideMetres: Float get() = size * TrailStore.TEXEL

    /** Texels written by the last [update] (stats, tests). */
    var texelsWritten = 0L
        private set

    private class Seen(var revision: Long, var originX: Float, var originZ: Float)

    private val seen = IdentityHashMap<TrailStore, Seen>()
    private val present = java.util.Collections.newSetFromMap(IdentityHashMap<TrailStore, Boolean>())
    private val changed = ArrayList<TrailTile>()
    private val removed = ArrayList<Long>()
    private var buffer = ByteArray(0)

    /** Follows the camera at world ([cameraX], [cameraZ]) and brings the window in step with [sources]. */
    fun update(cameraX: Float, cameraZ: Float, sources: List<TrailSource>) {
        texelsWritten = 0
        val cx = floor(cameraX / TrailStore.TEXEL).toInt()
        val cz = floor(cameraZ / TrailStore.TEXEL).toInt()
        var refreshAll = !valid
        // A terrain that went away, moved, or was cleared beyond what changesSince can describe
        present.clear()
        for (s in sources) present += s.store
        if (seen.keys.any { it !in present }) refreshAll = true
        for (s in sources) {
            val v = seen[s.store]
            if (v == null) { if (s.store.tileCount > 0) refreshAll = true; continue }
            if (v.originX != s.originX || v.originZ != s.originZ || v.revision < s.store.resetRevision) refreshAll = true
        }
        val newX = cx - size / 2
        val newZ = cz - size / 2
        if (refreshAll) {
            windowX = newX; windowZ = newZ; valid = true
            fill(windowX, windowZ, size, size, sources)
        } else if (abs(newX - windowX) > step || abs(newZ - windowZ) > step) {
            scroll(newX, newZ, sources)
        }
        if (!refreshAll) for (s in sources) patch(s, sources)
        seen.keys.retainAll(present)
        for (s in sources) {
            val v = seen.getOrPut(s.store) { Seen(0, 0f, 0f) }
            v.revision = s.store.revision; v.originX = s.originX; v.originZ = s.originZ
        }
    }

    /** Moves the window to start at ([newX], [newZ]) and fills only what came into view. */
    private fun scroll(newX: Int, newZ: Int, sources: List<TrailSource>) {
        val oldX = windowX
        val oldZ = windowZ
        windowX = newX; windowZ = newZ
        if (abs(newX - oldX) >= size || abs(newZ - oldZ) >= size) { fill(newX, newZ, size, size, sources); return }
        // Columns that came into view, over the new window's full height
        if (newX > oldX) fill(oldX + size, newZ, newX - oldX, size, sources)
        else if (newX < oldX) fill(newX, newZ, oldX - newX, size, sources)
        // Rows that came into view, over the columns the column strip did not cover
        val keepX0 = maxOf(newX, oldX)
        val keepX1 = minOf(newX, oldX) + size
        if (keepX1 <= keepX0) return
        if (newZ > oldZ) fill(keepX0, oldZ + size, keepX1 - keepX0, newZ - oldZ, sources)
        else if (newZ < oldZ) fill(keepX0, newZ, keepX1 - keepX0, oldZ - newZ, sources)
    }

    /** Re-fills the tiles of [s] that changed or went away since the last update, where they overlap the window. */
    private fun patch(s: TrailSource, sources: List<TrailSource>) {
        val v = seen[s.store] ?: return
        if (v.revision == s.store.revision) return
        s.store.changesSince(v.revision, changed, removed)
        for (t in changed) fillTile(s, t.tx, t.tz, sources)
        for (k in removed) fillTile(s, (k shr 32).toInt(), k.toInt(), sources)
    }

    /** Re-fills tile ([tx], [tz]) of [s] where it overlaps the window. */
    private fun fillTile(s: TrailSource, tx: Int, tz: Int, sources: List<TrailSource>) {
        val n = TrailStore.TILE_TEXELS
        // World texels the tile covers (one texel of margin for an origin off the 5 cm grid)
        val x0 = floor((s.originX + tx * TrailStore.TILE_METRES) / TrailStore.TEXEL).toInt() - 1
        val z0 = floor((s.originZ + tz * TrailStore.TILE_METRES) / TrailStore.TEXEL).toInt() - 1
        val ax = maxOf(x0, windowX)
        val az = maxOf(z0, windowZ)
        val bx = minOf(x0 + n + 2, windowX + size)
        val bz = minOf(z0 + n + 2, windowZ + size)
        if (bx > ax && bz > az) fill(ax, az, bx - ax, bz - az, sources)
    }

    /**
     * Writes world texels [x0, x0 + w) × [z0, z0 + h) (inside the window) from [sources]: the deepest trail over every
     * terrain, nearest store texel at each texel centre; then hands the rows to [target], split where they wrap.
     */
    private fun fill(x0: Int, z0: Int, w: Int, h: Int, sources: List<TrailSource>) {
        if (w <= 0 || h <= 0) return
        if (buffer.size < w * h) buffer = ByteArray(w * h)
        java.util.Arrays.fill(buffer, 0, w * h, 0)
        val texel = TrailStore.TEXEL
        for (s in sources) {
            if (s.store.tileCount == 0) continue
            s.store.forEachTile { t ->
                // World texel bounds of this tile, clipped to the region
                val tMinX = s.originX + t.tx * TrailStore.TILE_METRES
                val tMinZ = s.originZ + t.tz * TrailStore.TILE_METRES
                val ax = maxOf(x0, floor(tMinX / texel).toInt())
                val az = maxOf(z0, floor(tMinZ / texel).toInt())
                val bx = minOf(x0 + w, floor((tMinX + TrailStore.TILE_METRES) / texel).toInt() + 1)
                val bz = minOf(z0 + h, floor((tMinZ + TrailStore.TILE_METRES) / texel).toInt() + 1)
                for (gz in az until bz) {
                    val j = floor(((gz + 0.5f) * texel - tMinZ) / texel).toInt()
                    if (j !in 0 until TrailStore.TILE_TEXELS) continue
                    for (gx in ax until bx) {
                        val i = floor(((gx + 0.5f) * texel - tMinX) / texel).toInt()
                        if (i !in 0 until TrailStore.TILE_TEXELS) continue
                        val d = t.depthAt(i, j)
                        if (d <= 0f) continue
                        val b = encode(d)
                        val o = (gz - z0) * w + (gx - x0)
                        if (b > (buffer[o].toInt() and 255)) buffer[o] = b.toByte()
                    }
                }
            }
        }
        // Split along the texture's wrap
        var gz = z0
        while (gz < z0 + h) {
            val ty = Math.floorMod(gz, size)
            val rows = minOf(size - ty, z0 + h - gz)
            var gx = x0
            while (gx < x0 + w) {
                val tx = Math.floorMod(gx, size)
                val cols = minOf(size - tx, x0 + w - gx)
                target.write(tx, ty, cols, rows, buffer, (gz - z0) * w + (gx - x0), w)
                gx += cols
            }
            gz += rows
        }
        texelsWritten += w.toLong() * h
    }

    /** Forgets the window and every store: the next [update] refreshes everything (a new texture, a lost context). */
    fun invalidate() {
        valid = false
        seen.clear()
    }

    companion object {
        /** 2048² texels at 5 cm: 102.4 m around the camera (REN-44 §4.1). */
        const val DEFAULT_SIZE = 2048

        /** The window recentres once the camera is this many texels (1.6 m) off its centre. */
        const val DEFAULT_STEP = 32

        /** R8 value of [depth] metres. */
        fun encode(depth: Float): Int = (depth / TrailStore.MAX_DEPTH * 255f + 0.5f).toInt().coerceIn(0, 255)
    }
}
