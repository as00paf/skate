package com.pafoid.skate.editor.imgui.map

import com.pafoid.skate.editor.assetimport.osm.GeoBox
import com.pafoid.skate.editor.assetimport.osm.GeoPoint
import com.pafoid.skate.editor.assetimport.osm.map.TileKey
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/** EDT-71 (AST-17 §3.1): Web Mercator and the map camera, without ImGui or the network. */
class MapMathTest {
    private val paris = GeoPoint(48.8566, 2.3522)

    @Test
    fun webMercator_RoundTripsAtSeveralZooms() {
        for (zoom in listOf(0.0, 2.5, 10.0, 15.3, 19.0)) {
            for (p in listOf(paris, GeoPoint(-33.8688, 151.2093), GeoPoint(0.0, 0.0), GeoPoint(70.0, -179.0))) {
                val back = WebMercator.toGeo(WebMercator.x(p.lon, zoom), WebMercator.y(p.lat, zoom), zoom)
                assertEquals(p.lat, back.lat, 1e-9, "$p at $zoom")
                assertEquals(p.lon, back.lon, 1e-9, "$p at $zoom")
            }
        }
        // The equator and the prime meridian are the centre of the world square
        assertEquals(WebMercator.worldSize(3.0) / 2, WebMercator.x(0.0, 3.0), 1e-9)
        assertEquals(WebMercator.worldSize(3.0) / 2, WebMercator.y(0.0, 3.0), 1e-9)
    }

    @Test
    fun tileAt_MatchesTheSlippyMapScheme() {
        // Paris at z10 is tile 518/352 in the OSM scheme
        assertEquals(TileKey(10, 518, 352), WebMercator.tileAt(paris, 10))
        assertEquals(TileKey(0, 0, 0), WebMercator.tileAt(paris, 0))
        // Beyond the map edges: clamped
        assertEquals(TileKey(2, 3, 0), WebMercator.tileAt(GeoPoint(89.9, 179.99), 2))
    }

    @Test
    fun screenAndGeo_AreInverse_AndTheCentreIsMidView() {
        val view = MapView(paris, 15.0)
        val (sx, sy) = view.screenOf(paris, 800.0, 600.0)
        assertEquals(400.0, sx, 1e-6); assertEquals(300.0, sy, 1e-6)
        val p = view.geoAt(123.0, 456.0, 800.0, 600.0)
        val (bx, by) = view.screenOf(p, 800.0, 600.0)
        assertEquals(123.0, bx, 1e-6); assertEquals(456.0, by, 1e-6)
    }

    @Test
    fun zoomAt_KeepsThePointUnderTheCursor() {
        val view = MapView(paris, 14.0)
        val cursor = 650.0 to 120.0
        val under = view.geoAt(cursor.first, cursor.second, 800.0, 600.0)
        for (steps in listOf(1.0, 0.5, -2.0, 3.25)) {
            view.zoomAt(cursor.first, cursor.second, 800.0, 600.0, steps)
            val (sx, sy) = view.screenOf(under, 800.0, 600.0)
            assertEquals(cursor.first, sx, 1e-6, "after $steps")
            assertEquals(cursor.second, sy, 1e-6, "after $steps")
        }
    }

    @Test
    fun zoom_IsClamped() {
        val view = MapView(paris, 18.5)
        view.zoomAt(0.0, 0.0, 100.0, 100.0, 5.0)
        assertEquals(MapView.MAX_ZOOM, view.zoom)
        view.zoomAt(0.0, 0.0, 100.0, 100.0, -50.0)
        assertEquals(MapView.MIN_ZOOM, view.zoom)
    }

    @Test
    fun pan_MovesWhatWasUnderTheCursorWithIt() {
        val view = MapView(paris, 16.0)
        val p = view.geoAt(300.0, 200.0, 800.0, 600.0)
        view.pan(40.0, -25.0)
        val (sx, sy) = view.screenOf(p, 800.0, 600.0)
        assertEquals(340.0, sx, 1e-6); assertEquals(175.0, sy, 1e-6)
    }

    @Test
    fun fitBounds_ShowsTheWholeBoxAtTheLargestZoom() {
        val box = GeoBox.square(paris, 1000.0)
        val view = MapView()
        view.fitBounds(box, 800.0, 600.0, padding = 20.0)
        val (x0, y0) = view.screenOf(GeoPoint(box.north, box.west), 800.0, 600.0)
        val (x1, y1) = view.screenOf(GeoPoint(box.south, box.east), 800.0, 600.0)
        assertTrue(x0 >= 20.0 - 1e-6 && y0 >= 20.0 - 1e-6 && x1 <= 780.0 + 1e-6 && y1 <= 580.0 + 1e-6, "inside: $x0 $y0 $x1 $y1")
        // The limiting (vertical) side touches the padding
        assertEquals(560.0, y1 - y0, 1e-6)
    }

    @Test
    fun visibleTiles_CoverTheViewExactly_NearestFirst() {
        for (zoom in listOf(2.0, 9.4, 15.0, 17.75)) {
            val view = MapView(paris, zoom)
            val tiles = view.visibleTiles(800.0, 600.0)
            assertTrue(tiles.all { it.key.z == view.tileZoom })
            // Every view pixel is in a tile, unless it is off the world (at low zoom)
            val world = WebMercator.worldSize(view.zoom)
            for (sx in listOf(0.5, 399.0, 799.5)) for (sy in listOf(0.5, 299.0, 599.5)) {
                val wx = WebMercator.x(view.center.lon, view.zoom) + sx - 400
                val wy = WebMercator.y(view.center.lat, view.zoom) + sy - 300
                if (wx !in 0.0..world || wy !in 0.0..world) continue
                assertTrue(tiles.any { sx >= it.left && sx < it.left + it.size && sy >= it.top && sy < it.top + it.size }, "pixel $sx,$sy at $zoom")
            }
            // No tile entirely outside the view
            assertTrue(tiles.all { it.left < 800 && it.top < 600 && it.left + it.size > 0 && it.top + it.size > 0 }, "zoom $zoom")
            assertEquals(tiles.size, tiles.map { it.key }.toSet().size)
            val centre = tiles.first()
            assertTrue(400.0 in centre.left..(centre.left + centre.size) && 300.0 in centre.top..(centre.top + centre.size), "centre tile first at $zoom")
        }
        // At zoom 15, an 800 × 600 view needs 4 × 3 or 5 × 4 tiles of 256 px
        assertTrue(MapView(paris, 15.0).visibleTiles(800.0, 600.0).size in 12..20)
    }

    @Test
    fun sizeLabel_ReadsInMetresAndKm2() {
        assertEquals("640 m × 480 m (0.31 km²)", MapWidget.sizeLabel(640.0, 480.0))
    }

    private fun close(a: Double, b: Double, eps: Double) = abs(a - b) <= eps
}
