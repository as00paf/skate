package com.pafoid.skate.editor.assetimport.osm

import com.pafoid.skate.engine.assets.gltf.GlbMesh
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.Envelope
import org.locationtech.jts.geom.Geometry
import org.locationtech.jts.geom.GeometryFactory
import org.locationtech.jts.geom.LineString
import org.locationtech.jts.geom.LinearRing
import org.locationtech.jts.geom.Polygon
import org.locationtech.jts.geom.util.GeometryFixer
import org.locationtech.jts.operation.buffer.BufferParameters
import org.locationtech.jts.operation.overlayng.OverlayNG
import org.locationtech.jts.operation.overlayng.OverlayNGRobust
import org.locationtech.jts.operation.union.UnaryUnionOp
import org.locationtech.jts.simplify.TopologyPreservingSimplifier
import org.locationtech.jts.triangulate.polygon.ConstrainedDelaunayTriangulator
import kotlin.math.abs
import kotlin.math.sqrt

enum class SimplifyLevel(val tolerance: Double, val minBuildingArea: Double, val minPathLength: Double, val minBuildingHeight: Double, val dropMinorRoads: Boolean) {
    NONE(0.0, 0.0, 0.0, 0.0, false),
    MEDIUM(0.5, 15.0, 5.0, 0.0, false),
    STRONG(1.5, 40.0, 5.0, 4.0, true),
}

class MeshBuilder(private val name: String) {
    private var p = FloatArray(1024); private var n = FloatArray(1024); private var t = FloatArray(1024)
    private var i = IntArray(1024)
    private var pv = 0; private var tv = 0; private var iv = 0
    val vertexCount: Int get() = pv / 3

    fun vertex(x: Double, y: Double, z: Double, nx: Float, ny: Float, nz: Float, u: Double, v: Double): Int {
        if (pv + 3 > p.size) { p = p.copyOf(p.size * 2); n = n.copyOf(n.size * 2) }
        if (tv + 2 > t.size) t = t.copyOf(t.size * 2)
        p[pv] = x.toFloat(); p[pv + 1] = y.toFloat(); p[pv + 2] = z.toFloat()
        n[pv] = nx; n[pv + 1] = ny; n[pv + 2] = nz
        t[tv] = u.toFloat(); t[tv + 1] = v.toFloat()
        pv += 3; tv += 2
        return pv / 3 - 1
    }

    fun triangle(a: Int, b: Int, c: Int) {
        if (iv + 3 > i.size) i = i.copyOf(i.size * 2)
        i[iv] = a; i[iv + 1] = b; i[iv + 2] = c
        iv += 3
    }

    fun build(baseColor: FloatArray = floatArrayOf(1f, 1f, 1f, 1f)): GlbMesh =
        GlbMesh(name, p.copyOf(pv), n.copyOf(pv), t.copyOf(tv), i.copyOf(iv), baseColor)
}

/**
 * OSM polygons are repaired ([GeometryFixer]) before triangulation, so self-touching rings and duplicate nodes are
 * safe.
 */
object CityGeometry {
    val factory = GeometryFactory()

    /** The default height between stacked flat layers, 2 cm. */
    const val DEFAULT_LAYER_STEP = 0.02

    /** Storey height, in metres, like the window sizes below. */
    const val WINDOW_FLOOR = 3.0
    const val WINDOW_SILL = 0.9
    const val WINDOW_WIDTH = 1.4
    const val WINDOW_HEIGHT = 1.6
    const val WINDOW_BAY = 3.0

    /** Wall left bare at each corner. */
    const val WINDOW_EDGE = 0.6

    /** Wall left bare under the roof. */
    const val WINDOW_TOP_MARGIN = 0.3

    /**
     * Off the wall, outward: far enough apart that the wall, the interior and the glass do not z-fight across the
     * showcase city (24-bit depth).
     */
    const val WINDOW_INTERIOR_OFFSET = 0.08
    const val WINDOW_GLASS_OFFSET = 0.16

    fun layerLevel(material: CityMaterial): Int = when (material) {
        CityMaterial.GRASS, CityMaterial.WATER, CityMaterial.PLAZA -> 1
        CityMaterial.PATH -> 2
        CityMaterial.ROAD -> 3
        else -> 0
    }

    /**
     * Vertical offsets that keep layered flat surfaces from z-fighting (road above area above ground): [layerLevel]
     * times [step] metres (`CityOptions.layerStep`).
     */
    fun layerOffset(material: CityMaterial, step: Double = DEFAULT_LAYER_STEP): Double = layerLevel(material) * step

    fun ring(points: List<GeoPoint>, projection: LocalProjection): LinearRing? {
        val coords = points.map { Coordinate(projection.x(it.lon), projection.z(it.lat)) }.toMutableList()
        if (coords.size < 3) return null
        if (coords.first() != coords.last()) coords += Coordinate(coords.first())
        if (coords.size < 4) return null
        return factory.createLinearRing(coords.toTypedArray())
    }

    fun polygons(area: OsmArea, projection: LocalProjection): List<Polygon> {
        val holes = area.holes.mapNotNull { ring(it, projection) }.toTypedArray()
        val parts = area.outer.mapNotNull { ring(it, projection) }.map { shell ->
            factory.createPolygon(shell, holes.filter { shell.envelopeInternal.contains(it.envelopeInternal) }.toTypedArray())
        }
        return parts.flatMap { polygonsOf(GeometryFixer.fix(it)) }
    }

    fun line(way: OsmWay, projection: LocalProjection): LineString? {
        val coords = way.points.map { Coordinate(projection.x(it.lon), projection.z(it.lat)) }
            .fold(ArrayList<Coordinate>()) { acc, c -> if (acc.isEmpty() || acc.last().distance(c) > 1e-6) acc += c; acc }
        return if (coords.size >= 2) factory.createLineString(coords.toTypedArray()) else null
    }

    fun polygonsOf(geometry: Geometry): List<Polygon> =
        (0 until geometry.numGeometries).map(geometry::getGeometryN).flatMap {
            when (it) {
                is Polygon -> if (it.isEmpty || it.area <= 1e-6) emptyList() else listOf(it)
                else -> if (it.numGeometries > 1) polygonsOf(it) else emptyList()
            }
        }

    fun simplify(geometry: Geometry, level: SimplifyLevel): Geometry =
        if (level.tolerance <= 0.0) geometry else TopologyPreservingSimplifier.simplify(geometry, level.tolerance)

    /** Road ribbon: the line buffered with flat caps and mitre joins (mitre limit 2). */
    fun ribbon(line: LineString, halfWidth: Double): Geometry {
        val params = BufferParameters().apply {
            endCapStyle = BufferParameters.CAP_FLAT
            joinStyle = BufferParameters.JOIN_MITRE
            mitreLimit = 2.0
        }
        return org.locationtech.jts.operation.buffer.BufferOp.bufferOp(line, halfWidth, params)
    }

    /**
     * Which flat layer wins where two overlap, top first: roads, then paths, then the surfaces of the first level
     * (water, then plazas, then grass: water and pavement over vegetation).
     */
    val FLAT_ORDER = listOf(CityMaterial.ROAD, CityMaterial.PATH, CityMaterial.WATER, CityMaterial.PLAZA, CityMaterial.GRASS)

    class Stack(val layers: Map<CityMaterial, Geometry>, val covered: Geometry)

    fun stack(flat: Map<CityMaterial, Geometry>): Stack {
        var covered: Geometry = factory.createGeometryCollection()
        val out = LinkedHashMap<CityMaterial, Geometry>()
        val ordered = FLAT_ORDER.filter { it in flat } + flat.keys.filter { it !in FLAT_ORDER }
        for (m in ordered) {
            val g = flat.getValue(m)
            val own = if (covered.isEmpty) g else difference(g, covered)
            if (!own.isEmpty) out[m] = own
            covered = if (covered.isEmpty) g else overlay(covered, g, OverlayNG.UNION)
        }
        return Stack(out, covered)
    }

    /** Robust overlays (OverlayNG with snapping fallbacks): no TopologyException on nearly coincident OSM edges. */
    fun difference(a: Geometry, b: Geometry): Geometry = if (b.isEmpty) a else overlay(a, b, OverlayNG.DIFFERENCE)

    fun intersection(a: Geometry, b: Geometry): Geometry = overlay(a, b, OverlayNG.INTERSECTION)

    private fun overlay(a: Geometry, b: Geometry, op: Int): Geometry = OverlayNGRobust.overlay(a, b, op)

    fun union(geometries: List<Geometry>): Geometry =
        if (geometries.isEmpty()) factory.createGeometryCollection() else UnaryUnionOp.union(geometries)

    fun square(envelope: Envelope): Polygon = factory.toGeometry(envelope) as Polygon

    /** Up-facing triangles of [polygon] at height [y]; UVs are world X/Z in metres. */
    fun cap(polygon: Polygon, y: Double, out: MeshBuilder) {
        val triangles = runCatching { ConstrainedDelaunayTriangulator.triangulate(polygon) }.getOrNull() ?: return
        for (k in 0 until triangles.numGeometries) {
            val c = triangles.getGeometryN(k).coordinates
            if (c.size < 3) continue
            var (a, b, d) = Triple(c[0], c[1], c[2])
            // Normal +Y requires (b-a)×(d-a) to point up: in X/Z that is (bz-az)(dx-ax) - (bx-ax)(dz-az) > 0.
            val cross = (b.y - a.y) * (d.x - a.x) - (b.x - a.x) * (d.y - a.y)
            if (abs(cross) < 1e-9) continue
            if (cross < 0) { val tmp = b; b = d; d = tmp }
            val ia = out.vertex(a.x, y, a.y, 0f, 1f, 0f, a.x, a.y)
            val ib = out.vertex(b.x, y, b.y, 0f, 1f, 0f, b.x, b.y)
            val id = out.vertex(d.x, y, d.y, 0f, 1f, 0f, d.x, d.y)
            out.triangle(ia, ib, id)
        }
    }

    /**
     * Window panes on the outer walls: a row per [WINDOW_FLOOR] storey, spaced [WINDOW_BAY] apart and centred on each
     * wall long enough for one. Each window is a dark [interior] quad just off the wall with a [glass] quad in front of
     * it, both facing out like the walls; UVs span 0..1 per pane.
     */
    fun windows(polygon: Polygon, base: Double, top: Double, glass: MeshBuilder, interior: MeshBuilder) {
        val floors = ((top - base - WINDOW_TOP_MARGIN) / WINDOW_FLOOR).toInt()
        if (floors < 1) return
        val p = polygon.copy() as Polygon
        p.normalize()
        val c = p.exteriorRing.coordinates
        for (k in 0 until c.size - 1) {
            val a = c[k]; val b = c[k + 1]
            val dx = b.x - a.x; val dz = b.y - a.y
            val len = sqrt(dx * dx + dz * dz)
            val count = ((len - 2 * WINDOW_EDGE + WINDOW_BAY - WINDOW_WIDTH) / WINDOW_BAY).toInt()
            if (count < 1) continue
            val wall = Wall(a.x, a.y, dx / len, dz / len)
            val first = (len - (count - 1) * WINDOW_BAY - WINDOW_WIDTH) / 2
            for (f in 0 until floors) {
                val y0 = base + f * WINDOW_FLOOR + WINDOW_SILL
                for (w in 0 until count) {
                    val s = first + w * WINDOW_BAY
                    pane(wall, s, y0, WINDOW_INTERIOR_OFFSET, interior)
                    pane(wall, s, y0, WINDOW_GLASS_OFFSET, glass)
                }
            }
        }
    }

    /** A wall from (x, z) along the unit direction (ux, uz); its outward normal is (-uz, ux), as [walls] builds it. */
    private class Wall(val x: Double, val z: Double, val ux: Double, val uz: Double) {
        val nx: Double get() = -uz
        val nz: Double get() = ux
    }

    /** [along] metres along [wall], [offset] metres out from it, from height [y0] up. */
    private fun pane(wall: Wall, along: Double, y0: Double, offset: Double, out: MeshBuilder) {
        val ux = wall.ux; val uz = wall.uz; val nx = wall.nx; val nz = wall.nz
        val ox = wall.x + ux * along + nx * offset; val oz = wall.z + uz * along + nz * offset
        val ex = ox + ux * WINDOW_WIDTH; val ez = oz + uz * WINDOW_WIDTH
        val y1 = y0 + WINDOW_HEIGHT
        val fx = nx.toFloat(); val fz = nz.toFloat()
        val a0 = out.vertex(ox, y0, oz, fx, 0f, fz, 0.0, 0.0)
        val b0 = out.vertex(ex, y0, ez, fx, 0f, fz, 1.0, 0.0)
        val b1 = out.vertex(ex, y1, ez, fx, 0f, fz, 1.0, 1.0)
        val a1 = out.vertex(ox, y1, oz, fx, 0f, fz, 0.0, 1.0)
        out.triangle(a0, b0, b1)
        out.triangle(a0, b1, a1)
    }

    fun walls(polygon: Polygon, base: Double, top: Double, out: MeshBuilder) {
        if (top - base <= 0.01) return
        val p = polygon.copy() as Polygon
        p.normalize()
        val rings = listOf(p.exteriorRing) + (0 until p.numInteriorRing).map(p::getInteriorRingN)
        for (ring in rings) {
            val c = ring.coordinates
            var u = 0.0
            for (k in 0 until c.size - 1) {
                val a = c[k]; val b = c[k + 1]
                val dx = b.x - a.x; val dz = b.y - a.y
                val len = sqrt(dx * dx + dz * dz)
                if (len < 1e-6) continue
                val nx = (-dz / len).toFloat(); val nz = (dx / len).toFloat()
                val a0 = out.vertex(a.x, base, a.y, nx, 0f, nz, u, base)
                val b0 = out.vertex(b.x, base, b.y, nx, 0f, nz, u + len, base)
                val b1 = out.vertex(b.x, top, b.y, nx, 0f, nz, u + len, top)
                val a1 = out.vertex(a.x, top, a.y, nx, 0f, nz, u, top)
                out.triangle(a0, b0, b1)
                out.triangle(a0, b1, a1)
                u += len
            }
        }
    }
}
