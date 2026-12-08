package com.pafoid.skate.editor.imgui.map

import com.pafoid.skate.editor.assetimport.osm.GeoBox
import com.pafoid.skate.editor.assetimport.osm.GeoPoint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** EDT-71 (AST-17 §3.1): drawing, resizing and moving the area on the map, kept within 4 km². */
class AreaSelectionTest {
    private val w = 800.0
    private val h = 600.0
    private val view = MapView(GeoPoint(48.8566, 2.3522), 16.0)

    private fun screen(p: GeoPoint) = view.screenOf(p, w, h)

    @Test
    fun drawing_MakesTheBoxBetweenPressAndCursor() {
        val s = AreaSelection()
        assertFalse(s.begin(view, w, h, 100.0, 100.0, drawing = false), "not in Select area mode: the map pans")
        assertTrue(s.begin(view, w, h, 100.0, 100.0, drawing = true))
        s.drag(view, w, h, 300.0, 250.0)
        s.end()
        val b = s.box!!
        assertEquals(100.0 to 100.0, screen(GeoPoint(b.north, b.west)).let { Math.round(it.first).toDouble() to Math.round(it.second).toDouble() })
        assertEquals(300.0 to 250.0, screen(GeoPoint(b.south, b.east)).let { Math.round(it.first).toDouble() to Math.round(it.second).toDouble() })
        // Drawn up-left: still a proper box
        s.begin(view, w, h, 700.0, 500.0, drawing = true)
        s.drag(view, w, h, 600.0, 450.0)
        s.end()
        assertTrue(s.box!!.north > s.box!!.south && s.box!!.east > s.box!!.west)
    }

    @Test
    fun aClickWithoutDrag_DrawsNothing() {
        val s = AreaSelection()
        s.begin(view, w, h, 100.0, 100.0, drawing = true)
        s.end()
        assertNull(s.box)
    }

    @Test
    fun drawing_IsClampedTo4Km2_WithTheStartCornerFixed() {
        val zoomedOut = MapView(GeoPoint(48.8566, 2.3522), 12.0)
        val s = AreaSelection()
        s.begin(zoomedOut, w, h, 100.0, 100.0, drawing = true)
        s.drag(zoomedOut, w, h, 700.0, 550.0) // about 23 km × 17 km at z12
        val b = s.box!!
        assertTrue(b.areaKm2 <= GeoBox.MAX_AREA_KM2, "area ${b.areaKm2}")
        assertTrue(b.areaKm2 > GeoBox.MAX_AREA_KM2 * 0.99, "pulled back just to the cap: ${b.areaKm2}")
        val (x0, y0) = zoomedOut.screenOf(GeoPoint(b.north, b.west), w, h)
        assertEquals(100.0, x0, 1e-6); assertEquals(100.0, y0, 1e-6)
    }

    @Test
    fun handles_ResizeFromTheOppositeSide_AndInsideMoves() {
        val s = AreaSelection()
        s.set(GeoBox.square(view.center, 300.0))
        val b = s.box!!
        val (x0, y0) = screen(GeoPoint(b.north, b.west))
        val (x1, y1) = screen(GeoPoint(b.south, b.east))

        assertEquals(AreaSelection.Handle.SE, s.hit(view, w, h, x1 + 2, y1 - 2))
        assertEquals(AreaSelection.Handle.N, s.hit(view, w, h, (x0 + x1) / 2, y0))
        assertEquals(AreaSelection.Handle.INSIDE, s.hit(view, w, h, (x0 + x1) / 2, (y0 + y1) / 2))
        assertNull(s.hit(view, w, h, x1 + 50, y1 + 50))

        // Corner: the NW corner stays
        s.begin(view, w, h, x1, y1, drawing = false)
        s.drag(view, w, h, x1 + 40, y1 + 30)
        s.end()
        val c = s.box!!
        assertEquals(b.north, c.north, 1e-12); assertEquals(b.west, c.west, 1e-12)
        assertTrue(c.east > b.east && c.south < b.south)

        // East edge: only east moves
        val (ex, ey) = screen(GeoPoint((c.north + c.south) / 2, c.east))
        s.begin(view, w, h, ex, ey, drawing = false)
        s.drag(view, w, h, ex - 60, ey + 80)
        s.end()
        val d = s.box!!
        assertEquals(c.north, d.north, 1e-12); assertEquals(c.south, d.south, 1e-12); assertEquals(c.west, d.west, 1e-12)
        assertTrue(d.east < c.east)

        // Inside: moves, same size
        val (mx, my) = screen(d.center)
        s.begin(view, w, h, mx, my, drawing = true) // the area wins over drawing a new one
        s.drag(view, w, h, mx + 100, my + 50)
        s.end()
        val e = s.box!!
        assertEquals(d.east - d.west, e.east - e.west, 1e-12)
        assertEquals(d.north - d.south, e.north - e.south, 1e-9)
        assertTrue(e.west > d.west && e.north < d.north)
    }

    @Test
    fun set_ClampsAndReplaces() {
        val s = AreaSelection()
        s.set(GeoBox.square(view.center, 5000.0))
        assertNotNull(s.box)
        assertTrue(s.box!!.areaKm2 <= GeoBox.MAX_AREA_KM2 + 1e-9)
        s.set(null)
        assertNull(s.box)
    }
}
