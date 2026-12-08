package com.pafoid.skate.editor.imgui.map

import com.pafoid.skate.editor.assetimport.osm.GeoBox
import com.pafoid.skate.editor.assetimport.osm.GeoPoint
import com.pafoid.skate.editor.assetimport.osm.LocalProjection
import com.pafoid.skate.editor.assetimport.osm.OsmData
import kotlin.math.ceil
import kotlin.math.floor

/** What a drawn shape is: buildings grey, roads dark, parks and water by colour, the chunk grid as thin lines. */
enum class OverlayKind { BUILDING, ROAD, SURFACE, CHUNK_GRID }

/** One polyline of the overlay (closed rings repeat their first point). */
data class OverlayShape(val kind: OverlayKind, val points: List<GeoPoint>)

/**
 * The fetched data drawn on the map (AST-17 §3.1): the snapshot's buildings, roads and surfaces, and the chunk grid
 * the generator will cut the city into ([chunkSize] metres from the area's centre, as `CityBuilder` does). Pure: built
 * once per fetch, drawn every frame.
 */
class MapOverlay(val shapes: List<OverlayShape>) {
    fun count(kind: OverlayKind): Int = shapes.count { it.kind == kind }

    companion object {
        fun of(data: OsmData, box: GeoBox, chunkSize: Double): MapOverlay {
            val shapes = ArrayList<OverlayShape>()
            data.surfaces.forEach { a -> a.outer.forEach { shapes += OverlayShape(OverlayKind.SURFACE, it) } }
            data.roads.forEach { shapes += OverlayShape(OverlayKind.ROAD, it.points) }
            data.buildings.forEach { a -> a.outer.forEach { shapes += OverlayShape(OverlayKind.BUILDING, it) } }
            shapes += chunkGrid(box, chunkSize)
            return MapOverlay(shapes)
        }

        /** Lines between chunks inside [box]: local metres from its centre, every [chunkSize] (x east, z south). */
        fun chunkGrid(box: GeoBox, chunkSize: Double): List<OverlayShape> {
            if (chunkSize <= 0.0) return emptyList()
            val p = LocalProjection(box.center)
            val x0 = p.x(box.west); val x1 = p.x(box.east)
            val z0 = p.z(box.north); val z1 = p.z(box.south)
            val out = ArrayList<OverlayShape>()
            var k = ceil(x0 / chunkSize)
            while (k * chunkSize < x1 - EDGE_M) {
                val x = k * chunkSize
                if (x > x0 + EDGE_M) out += OverlayShape(OverlayKind.CHUNK_GRID, listOf(p.toGeo(x, z0), p.toGeo(x, z1)))
                k++
            }
            k = ceil(z0 / chunkSize)
            while (k * chunkSize < z1 - EDGE_M) {
                val z = k * chunkSize
                if (z > z0 + EDGE_M) out += OverlayShape(OverlayKind.CHUNK_GRID, listOf(p.toGeo(x0, z), p.toGeo(x1, z)))
                k++
            }
            return out
        }

        /** A chunk line closer than this to the area's border is not drawn (it would only thicken the outline). */
        private const val EDGE_M = 1.0

        /** Chunks the area spans, as the generator counts them (for the "N chunks" line before generating). */
        fun chunkCount(box: GeoBox, chunkSize: Double): Int {
            val p = LocalProjection(box.center)
            val nx = floor((p.x(box.east) - 1e-9) / chunkSize).toInt() - floor(p.x(box.west) / chunkSize).toInt() + 1
            val nz = floor((p.z(box.south) - 1e-9) / chunkSize).toInt() - floor(p.z(box.north) / chunkSize).toInt() + 1
            return nx * nz
        }
    }
}
