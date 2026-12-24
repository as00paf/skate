package com.pafoid.skate.editor.assetimport.osm

import com.pafoid.skate.engine.assets.serialization.array
import com.pafoid.skate.engine.assets.serialization.double
import com.pafoid.skate.engine.assets.serialization.lenientJson
import com.pafoid.skate.engine.assets.serialization.long
import com.pafoid.skate.engine.assets.serialization.obj
import com.pafoid.skate.engine.assets.serialization.string
import com.pafoid.skate.engine.assets.serialization.textOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.long

data class OsmWay(val id: Long, val tags: Map<String, String>, val points: List<GeoPoint>) {
    val isClosed: Boolean get() = points.size >= 4 && points.first() == points.last()
}

/** A polygon: a closed way, or an assembled multipolygon relation. Rings are closed (first == last). */
data class OsmArea(val id: Long, val tags: Map<String, String>, val outer: List<List<GeoPoint>>, val holes: List<List<GeoPoint>> = emptyList())

data class OsmData(
    val lines: List<OsmWay>,
    val areas: List<OsmArea>,
    val timestamp: String? = null,
) {
    val buildings: List<OsmArea> get() = areas.filter { OsmTags.isBuilding(it.tags) }
    val roads: List<OsmWay> get() = lines.filter { OsmTags.roadClass(it.tags) != null }
    val surfaces: List<OsmArea> get() = areas.filter { !OsmTags.isBuilding(it.tags) && OsmTags.surface(it.tags) != null }
}

object OsmTags {
    fun isBuilding(tags: Map<String, String>): Boolean = tags["building"].let { it != null && it != "no" } || tags.containsKey("building:part")

    fun roadClass(tags: Map<String, String>): RoadClass? {
        val highway = tags["highway"] ?: return null
        if (tags["area"] == "yes") return null
        return RoadClass.of(highway)
    }

    fun surface(tags: Map<String, String>): CityMaterial? = when {
        tags["natural"] == "water" || tags["waterway"] == "riverbank" || tags["landuse"] == "reservoir" -> CityMaterial.WATER
        tags["leisure"] == "park" || tags["leisure"] == "garden" || tags["landuse"] in GRASS_LANDUSE -> CityMaterial.GRASS
        tags.containsKey("area:highway") || tags["place"] == "square" || (tags["highway"] != null && tags["area"] == "yes") -> CityMaterial.PLAZA
        else -> null
    }

    private val GRASS_LANDUSE = setOf("grass", "recreation_ground", "village_green", "meadow")

    /** Height in metres: `height`, else `building:levels` × 3 m, else 9 m. */
    fun height(tags: Map<String, String>): Double =
        metres(tags["height"]) ?: tags["building:levels"]?.toDoubleOrNull()?.takeIf { it > 0 }?.let { it * LEVEL_HEIGHT } ?: DEFAULT_HEIGHT

    fun minHeight(tags: Map<String, String>): Double =
        metres(tags["min_height"]) ?: tags["building:min_level"]?.toDoubleOrNull()?.let { it * LEVEL_HEIGHT } ?: 0.0

    fun width(tags: Map<String, String>): Double? = metres(tags["width"])?.takeIf { it in 0.5..60.0 }

    /** `12`, `12 m`, `12.5m`; feet (`40'`) are converted. */
    fun metres(value: String?): Double? {
        val v = value?.trim()?.lowercase() ?: return null
        if (v.endsWith("'") || v.endsWith("ft")) return v.trimEnd('\'', 'f', 't', ' ').toDoubleOrNull()?.let { it * 0.3048 }?.takeIf { it > 0 }
        return v.removeSuffix("m").trim().toDoubleOrNull()?.takeIf { it > 0 && it < 1000 }
    }

    const val LEVEL_HEIGHT = 3.0
    const val DEFAULT_HEIGHT = 9.0
}

enum class RoadClass(val halfWidth: Double, val material: CityMaterial, val minor: Boolean = false) {
    MOTORWAY(7.0, CityMaterial.ROAD),
    PRIMARY(5.0, CityMaterial.ROAD),
    SECONDARY(4.5, CityMaterial.ROAD),
    TERTIARY(4.0, CityMaterial.ROAD),
    RESIDENTIAL(3.0, CityMaterial.ROAD),
    SERVICE(2.0, CityMaterial.ROAD, minor = true),
    PEDESTRIAN(3.0, CityMaterial.PATH),
    PATH(1.0, CityMaterial.PATH, minor = true);

    companion object {
        fun of(highway: String): RoadClass? = when (highway) {
            "motorway", "trunk", "motorway_link", "trunk_link" -> MOTORWAY
            "primary", "primary_link" -> PRIMARY
            "secondary", "secondary_link" -> SECONDARY
            "tertiary", "tertiary_link" -> TERTIARY
            "residential", "unclassified", "living_street", "road" -> RESIDENTIAL
            "service", "track" -> SERVICE
            "pedestrian" -> PEDESTRIAN
            "footway", "path", "cycleway", "steps", "bridleway", "corridor" -> PATH
            else -> null
        }
    }
}

enum class CityMaterial(val id: String) {
    WALL("wall"), ROOF("roof"), ROAD("road"), PATH("path"), GRASS("grass"), WATER("water"), PLAZA("plaza"),
    GROUND("ground"), GLASS("glass"), INTERIOR("interior")
}

object OsmParser {
    fun parse(text: String): OsmData {
        val root = lenientJson.parseToJsonElement(text).jsonObject
        val lines = ArrayList<OsmWay>()
        val areas = ArrayList<OsmArea>()
        root.array("elements").orEmpty().forEach { element ->
            val obj = element as? JsonObject ?: return@forEach
            val tags = tags(obj)
            when (obj.string("type")) {
                "way" -> {
                    val way = OsmWay(obj.long("id") ?: 0, tags, geometry(obj))
                    if (way.points.size < 2) return@forEach
                    if (way.isClosed && isAreaTagged(tags)) areas += OsmArea(way.id, tags, listOf(way.points))
                    else lines += way
                }
                "relation" -> relation(obj, tags)?.let { areas += it }
            }
        }
        val timestamp = root.obj("osm3s")?.string("timestamp_osm_base")
        return OsmData(lines, areas, timestamp)
    }

    private fun isAreaTagged(tags: Map<String, String>): Boolean =
        OsmTags.isBuilding(tags) || OsmTags.surface(tags) != null

    private fun relation(obj: JsonObject, tags: Map<String, String>): OsmArea? {
        if (tags["type"] != "multipolygon" || !isAreaTagged(tags)) return null
        val members = obj.array("members").orEmpty().mapNotNull { it as? JsonObject }.filter {
            it.string("type") == "way"
        }
        fun rings(role: String) = RingAssembler.join(members.filter { it.string("role").orEmpty() == role }.map(::geometry))
        val outer = rings("outer") + rings("")
        if (outer.isEmpty()) return null
        return OsmArea(obj.long("id") ?: 0, tags - "type", outer, rings("inner"))
    }

    private fun tags(obj: JsonObject): Map<String, String> =
        obj.obj("tags")?.mapValues { it.value.textOrNull().orEmpty() }.orEmpty()

    private fun geometry(obj: JsonObject): List<GeoPoint> =
        obj.array("geometry").orEmpty().mapNotNull { p ->
            val o = p as? JsonObject ?: return@mapNotNull null
            val lat = o.double("lat") ?: return@mapNotNull null
            val lon = o.double("lon") ?: return@mapNotNull null
            GeoPoint(lat, lon)
        }
}

object RingAssembler {
    fun join(segments: List<List<GeoPoint>>): List<List<GeoPoint>> {
        val open = segments.filter { it.size >= 2 }.map { it.toMutableList() }.toMutableList()
        val rings = ArrayList<List<GeoPoint>>()
        while (open.isNotEmpty()) {
            val ring = open.removeAt(0)
            var grown = true
            while (ring.first() != ring.last() && grown) {
                grown = false
                val i = open.indexOfFirst { it.first() == ring.last() || it.last() == ring.last() }
                if (i >= 0) {
                    val next = open.removeAt(i)
                    ring += (if (next.first() == ring.last()) next else next.reversed()).drop(1)
                    grown = true
                }
            }
            if (ring.size >= 4 && ring.first() == ring.last()) rings += ring
        }
        return rings
    }
}
