package com.pafoid.skate.engine.render.terrain.deform

import com.pafoid.skate.engine.terrain.surface.TrailStore
import com.pafoid.skate.engine.terrain.surface.TrailTile
import java.util.Arrays
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.floor

/** The world position of [store]'s local origin is ([originX], [originZ]). */
class TrailSource(var store: TrailStore, var originX: Float, var originZ: Float)

/**
 * An upload cache of the [TrailStore]s, never read back. Toroidal: world texel (gx, gz) lives at (gx mod [size], gz mod
 * [size]), so the shader needs no offset and a camera move only fills the newly exposed strips.
 */
class DeformationField(
    val size: Int = DEFAULT_SIZE,
    private val target: Target,
    val step: Int = DEFAULT_STEP,
) {
    /** Row stride [stride] in [data]. */
    fun interface Target {
        fun write(x: Int, y: Int, width: Int, height: Int, data: ByteArray, offset: Int, stride: Int)
    }

    /** Valid once [update] ran. */
    var windowX = 0
        private set
    var windowZ = 0
        private set
    var valid = false
        private set

    /** World metres; its side is [size] × [TrailStore.TEXEL]. */
    val minX: Float get() = windowX * TrailStore.TEXEL
    val minZ: Float get() = windowZ * TrailStore.TEXEL
    val sideMetres: Float get() = size * TrailStore.TEXEL

    /** Stats, tests. */
    var texelsWritten = 0L
        private set

    private class Seen(var revision: Long, var originX: Float, var originZ: Float)

    private val seen = IdentityHashMap<TrailStore, Seen>()
    private val present = Collections.newSetFromMap(IdentityHashMap<TrailStore, Boolean>())
    private val changed = ArrayList<TrailTile>()
    private val removed = ArrayList<Long>()
    private var buffer = ByteArray(0)

    private val boxes = ChangedBoxes()

    /** The tile column of each field column in [fill]. */
    private var columns = IntArray(0)

    /** Starts over for a terrain that went away, moved, or was cleared beyond what changesSince can describe. */
    fun update(cameraX: Float, cameraZ: Float, sources: List<TrailSource>) {
        texelsWritten = 0
        val cx = floor(cameraX / TrailStore.TEXEL).toInt()
        val cz = floor(cameraZ / TrailStore.TEXEL).toInt()
        var refreshAll = !valid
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

    /** Fills only what came into view. */
    private fun scroll(newX: Int, newZ: Int, sources: List<TrailSource>) {
        val oldX = windowX
        val oldZ = windowZ
        windowX = newX; windowZ = newZ
        if (abs(newX - oldX) >= size || abs(newZ - oldZ) >= size) { fill(newX, newZ, size, size, sources); return }
        if (newX > oldX) fill(oldX + size, newZ, newX - oldX, size, sources)
        else if (newX < oldX) fill(newX, newZ, oldX - newX, size, sources)
        val keepX0 = maxOf(newX, oldX)
        val keepX1 = minOf(newX, oldX) + size
        if (keepX1 <= keepX0) return
        if (newZ > oldZ) fill(keepX0, oldZ + size, keepX1 - keepX0, newZ - oldZ, sources)
        else if (newZ < oldZ) fill(keepX0, newZ, keepX1 - keepX0, oldZ - newZ, sources)
    }

    /** Where they overlap the window. */
    private fun patch(s: TrailSource, sources: List<TrailSource>) {
        val v = seen[s.store] ?: return
        if (v.revision == s.store.revision) return
        s.store.changesSince(v.revision, changed, removed)
        boxes.clear()
        for (t in changed) addTile(s, t.tx, t.tz, t.takeIf { v.revision >= t.changedAfter })
        for (k in removed) addTile(s, (k shr 32).toInt(), k.toInt())
        boxes.forEachUpload { x, z, w, h -> fill(x, z, w, h, sources) }
    }

    /** Only what changed in [part], or the whole tile. One texel of margin covers an origin off the 5 cm grid. */
    private fun addTile(s: TrailSource, tx: Int, tz: Int, part: TrailTile? = null) {
        val last = TrailStore.TILE_TEXELS - 1
        val x0 = floor((s.originX + tx * TrailStore.TILE_METRES) / TrailStore.TEXEL).toInt()
        val z0 = floor((s.originZ + tz * TrailStore.TILE_METRES) / TrailStore.TEXEL).toInt()
        boxes.add(
            maxOf(x0 - 1 + (part?.minI ?: 0), windowX),
            maxOf(z0 - 1 + (part?.minJ ?: 0), windowZ),
            minOf(x0 + 2 + (part?.maxI ?: last), windowX + size),
            minOf(z0 + 2 + (part?.maxJ ?: last), windowZ + size),
        )
    }

    /**
     * The deepest trail over every terrain, nearest store texel at each texel centre; rows are split where they wrap.
     */
    private fun fill(x0: Int, z0: Int, w: Int, h: Int, sources: List<TrailSource>) {
        if (w <= 0 || h <= 0) return
        if (buffer.size < w * h) buffer = ByteArray(w * h)
        Arrays.fill(buffer, 0, w * h, 0)
        val texel = TrailStore.TEXEL
        for (s in sources) {
            if (s.store.tileCount == 0) continue
            forEachTileIn(s, x0 until x0 + w, z0 until z0 + h) { t ->
                val tMinX = s.originX + t.tx * TrailStore.TILE_METRES
                val tMinZ = s.originZ + t.tz * TrailStore.TILE_METRES
                val ax = maxOf(x0, floor(tMinX / texel).toInt())
                val az = maxOf(z0, floor(tMinZ / texel).toInt())
                val bx = minOf(x0 + w, floor((tMinX + TrailStore.TILE_METRES) / texel).toInt() + 1)
                val bz = minOf(z0 + h, floor((tMinZ + TrailStore.TILE_METRES) / texel).toInt() + 1)
                if (columns.size < w) columns = IntArray(w)
                for (gx in ax until bx) columns[gx - x0] = floor(((gx + 0.5f) * texel - tMinX) / texel).toInt()
                for (gz in az until bz) {
                    val j = floor(((gz + 0.5f) * texel - tMinZ) / texel).toInt()
                    if (j !in 0 until TrailStore.TILE_TEXELS) continue
                    for (gx in ax until bx) {
                        val i = columns[gx - x0]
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

    /** At least the tiles that overlap columns [xs] and rows [zs]. */
    private inline fun forEachTileIn(
        s: TrailSource, xs: IntRange, zs: IntRange, crossinline action: (TrailTile) -> Unit,
    ) {
        val txs = tileOf(xs.first, s.originX) - 1..tileOf(xs.last, s.originX) + 1
        val tzs = tileOf(zs.first, s.originZ) - 1..tileOf(zs.last, s.originZ) + 1
        if ((txs.last - txs.first + 1L) * (tzs.last - tzs.first + 1L) >= s.store.tileCount) {
            s.store.forEachTile { action(it) }
        } else {
            for (tz in tzs) for (tx in txs) s.store.tile(tx, tz)?.let(action)
        }
    }

    private fun tileOf(texel: Int, origin: Float): Int =
        floor((texel * TrailStore.TEXEL - origin) / TrailStore.TILE_METRES).toInt()

    /** The next [update] refreshes everything (a new texture, a lost context). */
    fun invalidate() {
        valid = false
        seen.clear()
    }

    companion object {
        /** 2048² texels at 5 cm: 102.4 m around the camera. */
        const val DEFAULT_SIZE = 2048

        /** 1.6 m. */
        const val DEFAULT_STEP = 32

        fun encode(depth: Float): Int = (depth / TrailStore.MAX_DEPTH * 255f + 0.5f).toInt().coerceIn(0, 255)
    }
}
