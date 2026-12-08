package com.pafoid.skate.editor.imgui.map

import com.pafoid.skate.editor.assetimport.osm.GeoBox
import com.pafoid.skate.editor.assetimport.osm.GeoPoint
import com.pafoid.skate.editor.assetimport.osm.map.TileKey
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow

/** A tile to draw: its address and where it goes in the view (pixels from the view's top-left, [size] square). */
data class VisibleTile(val key: TileKey, val left: Double, val top: Double, val size: Double)

/**
 * The map's camera (AST-17 §3.1, EDT-71): the geographic point at the view's centre and a fractional zoom. Screen
 * positions are pixels from the view's top-left for a view of `width × height`. Pure state: the widget draws it.
 */
class MapView(center: GeoPoint = GeoPoint(48.8566, 2.3522), zoom: Double = 15.0) {
    var center: GeoPoint = center
        private set
    var zoom: Double = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        private set

    fun centerOn(point: GeoPoint, zoom: Double = this.zoom) {
        this.zoom = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        center = clampLat(point)
    }

    private fun cx() = WebMercator.x(center.lon, zoom)
    private fun cy() = WebMercator.y(center.lat, zoom)

    /** Where [point] is drawn in a [width] × [height] view. */
    fun screenOf(point: GeoPoint, width: Double, height: Double): Pair<Double, Double> =
        (WebMercator.x(point.lon, zoom) - cx() + width / 2) to (WebMercator.y(point.lat, zoom) - cy() + height / 2)

    /** The geographic point under pixel ([sx], [sy]). */
    fun geoAt(sx: Double, sy: Double, width: Double, height: Double): GeoPoint =
        WebMercator.toGeo(cx() + sx - width / 2, cy() + sy - height / 2, zoom)

    /** Moves the map with the mouse: what was under the cursor follows it by ([dx], [dy]) pixels. */
    fun pan(dx: Double, dy: Double) {
        val world = WebMercator.worldSize(zoom)
        val x = (cx() - dx).let { ((it % world) + world) % world }
        val y = (cy() - dy).coerceIn(0.0, world)
        center = WebMercator.toGeo(x, y, zoom)
    }

    /** Zooms by [steps] (wheel notches × [WHEEL_STEP], or 1 for a double-click) keeping the point under the cursor fixed. */
    fun zoomAt(sx: Double, sy: Double, width: Double, height: Double, steps: Double) {
        val anchor = geoAt(sx, sy, width, height)
        val next = (zoom + steps).coerceIn(MIN_ZOOM, MAX_ZOOM)
        if (next == zoom) return
        zoom = next
        // Put the anchor back under the cursor
        val ax = WebMercator.x(anchor.lon, zoom)
        val ay = WebMercator.y(anchor.lat, zoom)
        center = WebMercator.toGeo(ax - (sx - width / 2), ay - (sy - height / 2), zoom)
    }

    /** Centres [box] and zooms so it fills the view, [padding] pixels from each edge. */
    fun fitBounds(box: GeoBox, width: Double, height: Double, padding: Double = 24.0) {
        val dx = WebMercator.x(box.east, 0.0) - WebMercator.x(box.west, 0.0)
        val dy = WebMercator.y(box.south, 0.0) - WebMercator.y(box.north, 0.0)
        val w = (width - 2 * padding).coerceAtLeast(1.0)
        val h = (height - 2 * padding).coerceAtLeast(1.0)
        val zx = if (dx > 0) log2(w / dx) else MAX_ZOOM
        val zy = if (dy > 0) log2(h / dy) else MAX_ZOOM
        zoom = min(zx, zy).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val mx = (WebMercator.x(box.west, zoom) + WebMercator.x(box.east, zoom)) / 2
        val my = (WebMercator.y(box.north, zoom) + WebMercator.y(box.south, zoom)) / 2
        center = WebMercator.toGeo(mx, my, zoom)
    }

    /** Integer zoom of the tiles drawn: the fractional zoom rounded down. */
    val tileZoom: Int get() = floor(zoom).toInt().coerceIn(0, MAX_ZOOM.toInt())

    /** The tiles covering a [width] × [height] view, nearest the centre first (they load first). */
    fun visibleTiles(width: Double, height: Double): List<VisibleTile> {
        val z = tileZoom
        val n = 1 shl z
        val size = WebMercator.TILE * 2.0.pow(zoom - z)
        val left = cx() - width / 2
        val top = cy() - height / 2
        val x0 = floor(left / size).toInt().coerceAtLeast(0)
        val y0 = floor(top / size).toInt().coerceAtLeast(0)
        val x1 = floor((left + width) / size).toInt().coerceAtMost(n - 1)
        val y1 = floor((top + height) / size).toInt().coerceAtMost(n - 1)
        val out = ArrayList<VisibleTile>()
        for (ty in y0..y1) for (tx in x0..x1) out += VisibleTile(TileKey(z, tx, ty), tx * size - left, ty * size - top, size)
        return out.sortedBy { hypot(it.left + size / 2 - width / 2, it.top + size / 2 - height / 2) }
    }

    private fun clampLat(p: GeoPoint) = GeoPoint(p.lat.coerceIn(-WebMercator.MAX_LAT, WebMercator.MAX_LAT), p.lon)

    private fun log2(v: Double) = ln(v) / ln(2.0)

    companion object {
        const val MIN_ZOOM = 2.0
        const val MAX_ZOOM = 19.0

        /** Zoom change per mouse-wheel notch. */
        const val WHEEL_STEP = 0.5
    }
}
