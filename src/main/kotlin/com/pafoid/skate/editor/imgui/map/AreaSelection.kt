package com.pafoid.skate.editor.imgui.map

import com.pafoid.skate.editor.assetimport.osm.GeoBox
import com.pafoid.skate.editor.assetimport.osm.GeoPoint
import kotlin.math.abs
import kotlin.math.pow

/**
 * The area picked on the map (AST-17 §3.1, EDT-71): drawn by dragging (in "Select area" mode), resized by its corner
 * and edge handles, moved by dragging inside. While dragging it is kept within [maxKm2] by pulling the moving sides
 * back towards the fixed ones, so the size shown is always one that can be fetched. Pure state over a [MapView].
 */
class AreaSelection(private val maxKm2: Double = GeoBox.MAX_AREA_KM2) {
    /** What a press grabbed. */
    enum class Handle(val west: Boolean = false, val east: Boolean = false, val south: Boolean = false, val north: Boolean = false) {
        NW(west = true, north = true), N(north = true), NE(east = true, north = true), E(east = true),
        SE(east = true, south = true), S(south = true), SW(west = true, south = true), W(west = true),
        INSIDE,
    }

    var box: GeoBox? = null
        private set

    /** True while a draw, resize or move is in progress. */
    val isDragging: Boolean get() = mode != Mode.NONE

    private enum class Mode { NONE, DRAW, RESIZE, MOVE }

    private var mode = Mode.NONE
    private var handle: Handle? = null
    private var start: GeoPoint? = null
    private var original: GeoBox? = null

    /** Replaces the area (link, search, size preset), clamped to the maximum size. */
    fun set(box: GeoBox?) {
        this.box = box?.clamped(maxKm2)
        mode = Mode.NONE
    }

    /** The handle under pixel ([sx], [sy]), or null. Handles win over the inside. */
    fun hit(view: MapView, w: Double, h: Double, sx: Double, sy: Double): Handle? {
        val b = box ?: return null
        val (x0, y0) = view.screenOf(GeoPoint(b.north, b.west), w, h)
        val (x1, y1) = view.screenOf(GeoPoint(b.south, b.east), w, h)
        val xm = (x0 + x1) / 2
        val ym = (y0 + y1) / 2
        val points = listOf(
            Handle.NW to (x0 to y0), Handle.N to (xm to y0), Handle.NE to (x1 to y0), Handle.E to (x1 to ym),
            Handle.SE to (x1 to y1), Handle.S to (xm to y1), Handle.SW to (x0 to y1), Handle.W to (x0 to ym),
        )
        points.firstOrNull { (_, p) -> abs(p.first - sx) <= HANDLE_PX && abs(p.second - sy) <= HANDLE_PX }?.let { return it.first }
        return if (sx in x0..x1 && sy in y0..y1) Handle.INSIDE else null
    }

    /**
     * A press at ([sx], [sy]): grabs a handle or the inside of the area, else starts drawing a new one when
     * [drawing]. False when the press is not for the selection (the map pans instead).
     */
    fun begin(view: MapView, w: Double, h: Double, sx: Double, sy: Double, drawing: Boolean): Boolean {
        val g = view.geoAt(sx, sy, w, h)
        val grabbed = hit(view, w, h, sx, sy)
        mode = when {
            grabbed == Handle.INSIDE -> Mode.MOVE
            grabbed != null -> Mode.RESIZE
            drawing -> Mode.DRAW
            else -> return false
        }
        handle = grabbed
        start = g
        original = box
        return true
    }

    /** The cursor moved to ([sx], [sy]) during a drag. */
    fun drag(view: MapView, w: Double, h: Double, sx: Double, sy: Double) {
        val g = view.geoAt(sx, sy, w, h)
        val s = start ?: return
        box = when (mode) {
            Mode.NONE -> return
            Mode.DRAW -> clampFrom(s.lon, s.lat, g.lon, g.lat, movesLon = true, movesLat = true)
            Mode.MOVE -> original?.let { o ->
                val dLat = (g.lat - s.lat).coerceIn(-WebMercator.MAX_LAT - o.south, WebMercator.MAX_LAT - o.north)
                val dLon = g.lon - s.lon
                GeoBox(o.south + dLat, o.west + dLon, o.north + dLat, o.east + dLon)
            }
            Mode.RESIZE -> original?.let { o ->
                val hd = handle!!
                // The fixed sides are the anchor; the grabbed ones follow the cursor
                val anchorLon = if (hd.west) o.east else o.west
                val anchorLat = if (hd.north) o.south else o.north
                val lon = when { hd.west -> g.lon; hd.east -> g.lon; else -> if (anchorLon == o.west) o.east else o.west }
                val lat = when { hd.north -> g.lat; hd.south -> g.lat; else -> if (anchorLat == o.north) o.south else o.north }
                clampFrom(anchorLon, anchorLat, lon, lat, movesLon = hd.west || hd.east, movesLat = hd.north || hd.south)
            }
        } ?: box
    }

    fun end() {
        mode = Mode.NONE
        handle = null
        start = null
        original = null
        // A click without a drag draws nothing
        box?.let { if (it.north - it.south <= 0.0 || it.east - it.west <= 0.0) box = null }
    }

    /**
     * The box from the anchor ([aLon], [aLat]) to ([lon], [lat]); when larger than [maxKm2], the moving sides are pulled
     * back towards the anchor (both by the same factor when both move), so the anchor never moves.
     */
    private fun clampFrom(aLon: Double, aLat: Double, lon: Double, lat: Double, movesLon: Boolean, movesLat: Boolean): GeoBox {
        var mLon = lon
        var mLat = lat
        val raw = boxOf(aLon, aLat, mLon, mLat)
        val area = raw.areaKm2
        if (area > maxKm2 && area > 0.0) {
            val dims = (if (movesLon) 1 else 0) + (if (movesLat) 1 else 0)
            val k = (maxKm2 / area).pow(1.0 / dims.coerceAtLeast(1)) * SAFETY
            if (movesLon) mLon = aLon + (mLon - aLon) * k
            if (movesLat) mLat = aLat + (mLat - aLat) * k
        }
        return boxOf(aLon, aLat, mLon, mLat)
    }

    private fun boxOf(lon0: Double, lat0: Double, lon1: Double, lat1: Double) =
        GeoBox(minOf(lat0, lat1), minOf(lon0, lon1), maxOf(lat0, lat1), maxOf(lon0, lon1))

    companion object {
        /** Half the side of a handle's hit square, in pixels. */
        const val HANDLE_PX = 6.0

        /** The area is measured at its centre: stay a hair under the cap so a pulled-back box never reads above it. */
        private const val SAFETY = 0.999
    }
}
