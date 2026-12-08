package com.pafoid.skate.editor.imgui.map

import com.pafoid.skate.editor.assetimport.osm.GeoPoint
import com.pafoid.skate.editor.assetimport.osm.map.TileKey
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh

/**
 * Web Mercator (EPSG:3857) as slippy maps use it (AST-17 §3.1): "world pixels" at a zoom, where the whole world is
 * [TILE] × 2^zoom pixels square, x east from 180° W and y south from [MAX_LAT]. Zoom may be fractional.
 */
object WebMercator {
    /** Screen pixels of one tile at an integer zoom. */
    const val TILE = 256.0

    /** Latitudes beyond this are outside the square map. */
    const val MAX_LAT = 85.05112878

    fun worldSize(zoom: Double): Double = TILE * 2.0.pow(zoom)

    fun x(lon: Double, zoom: Double): Double = (lon + 180.0) / 360.0 * worldSize(zoom)

    fun y(lat: Double, zoom: Double): Double {
        val s = sin(Math.toRadians(lat.coerceIn(-MAX_LAT, MAX_LAT)))
        return (0.5 - ln((1 + s) / (1 - s)) / (4 * PI)) * worldSize(zoom)
    }

    fun lon(x: Double, zoom: Double): Double = x / worldSize(zoom) * 360.0 - 180.0

    fun lat(y: Double, zoom: Double): Double = Math.toDegrees(atan(sinh(PI - 2 * PI * y / worldSize(zoom))))

    fun toGeo(x: Double, y: Double, zoom: Double): GeoPoint = GeoPoint(lat(y, zoom), lon(x, zoom))

    /** The tile at integer [z] holding [point] (clamped to the map). */
    fun tileAt(point: GeoPoint, z: Int): TileKey {
        val n = 1 shl z
        val tx = floor(x(point.lon, z.toDouble()) / TILE).toInt().coerceIn(0, n - 1)
        val ty = floor(y(point.lat, z.toDouble()) / TILE).toInt().coerceIn(0, n - 1)
        return TileKey(z, tx, ty)
    }
}
