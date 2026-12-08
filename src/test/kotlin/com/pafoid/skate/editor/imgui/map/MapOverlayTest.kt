package com.pafoid.skate.editor.imgui.map

import com.pafoid.skate.editor.assetimport.osm.GeoBox
import com.pafoid.skate.editor.assetimport.osm.GeoPoint
import com.pafoid.skate.editor.assetimport.osm.OsmDataTest
import com.pafoid.skate.editor.assetimport.osm.OsmParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** EDT-71: the fetched data and the chunk grid drawn over the map. */
class MapOverlayTest {
    @Test
    fun overlay_HasAShapePerFeature_AndTheChunkGrid() {
        val data = OsmParser.parse(OsmDataTest.fixture())
        val overlay = MapOverlay.of(data, OsmDataTest.BOX, 128.0)
        assertEquals(data.buildings.sumOf { it.outer.size }, overlay.count(OverlayKind.BUILDING))
        assertEquals(data.roads.size, overlay.count(OverlayKind.ROAD))
        assertEquals(data.surfaces.sumOf { it.outer.size }, overlay.count(OverlayKind.SURFACE))
        // 400 m from the centre in 128 m chunks: lines at -128, 0, 128 each way
        assertEquals(6, overlay.count(OverlayKind.CHUNK_GRID))
        assertEquals(16, MapOverlay.chunkCount(OsmDataTest.BOX, 128.0))
    }

    @Test
    fun chunkGrid_LinesStayInsideTheArea() {
        val box = GeoBox.square(GeoPoint(41.38, 2.16), 1000.0)
        val lines = MapOverlay.chunkGrid(box, 250.0)
        assertEquals(3 + 3, lines.size)
        val eps = 1e-9
        assertTrue(lines.all { l -> l.points.all { it.lat in box.south - eps..box.north + eps && it.lon in box.west - eps..box.east + eps } })
        // Chunks are cut from the area's centre: a small area still spans the four chunks around it
        assertEquals(4, MapOverlay.chunkCount(GeoBox.square(GeoPoint(41.38, 2.16), 100.0), 256.0))
    }
}
