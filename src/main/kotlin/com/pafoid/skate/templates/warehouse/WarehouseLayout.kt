package com.pafoid.skate.templates.warehouse

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import org.joml.Vector3f

internal data class Area(val west: Float, val east: Float, val south: Float, val north: Float) {
    fun contains(x: Float, z: Float) = x > west && x < east && z > south && z < north
}

internal object WarehouseLayout {
    private const val PARK_EDGE = PrefabsGenerator.PARK_SIZE / 2f
    private const val PATCHES_WEST = -PARK_EDGE - PrefabsGenerator.TRAIL_PATCH_SIZE

    val PARK = Area(-PARK_EDGE, PARK_EDGE, -PARK_EDGE, PARK_EDGE)
    val TRAIL_PATCHES =
        Area(PATCHES_WEST, -PARK_EDGE, -PrefabsGenerator.TRAIL_PATCH_SIZE, PrefabsGenerator.TRAIL_PATCH_SIZE)
    val HALL = Area(-33f, 21f, -PARK_EDGE, 24f)
    val YARD = Area(-20f, 14f, -40f, -PARK_EDGE)
    val DOOR = Area(-12.5f, 6.5f, 0f, 5.2f)
    val BASIN = Area(
        PrefabsGenerator.BASIN_X - PrefabsGenerator.BASIN_HALF_X - PrefabsGenerator.BASIN_WALL,
        PrefabsGenerator.BASIN_X + PrefabsGenerator.BASIN_HALF_X + PrefabsGenerator.BASIN_WALL,
        PrefabsGenerator.BASIN_NORTH_Z - PrefabsGenerator.BASIN_LENGTH - PrefabsGenerator.BASIN_WALL,
        -PARK_EDGE,
    )

    const val WALL = 0.3f
    const val EAVES = 7.5f
    const val RIDGE = 10.5f
    const val RIDGE_Z = 2f
    const val FENCE_HEIGHT = 4f

    val TRUSSES = listOf(-24f, -15f, -6f, 3f, 12f)
    val WINDOW_BAYS = listOf(-28.5f, -19.5f, -10.5f, -1.5f, 7.5f, 16.5f)

    val HALL_LAMPS = listOf(-19.5f, 7.5f).flatMap { x -> listOf(Vector3f(x, 6.7f, -8f), Vector3f(x, 6.7f, 12f)) }
    val YARD_LAMPS = listOf(Vector3f(-1.5f, 6f, -21.6f))

    val CAMERA_SPOTS = mapOf(
        "DoorWest" to Vector3f(-15f, 3.5f, -16.9f),
        "DoorEast" to Vector3f(10.9f, 3.5f, -16.9f),
        "Patches" to Vector3f(-27f, 3.5f, -8f),
        "PatchesNorth" to Vector3f(-27f, 3.5f, 12f),
        "YardWest" to Vector3f(-15f, 3.2f, -23.4f),
        "YardEast" to Vector3f(10.9f, 3.2f, -23.4f),
        "YardSouthWest" to Vector3f(-14f, 3.2f, -35f),
        "YardSouthEast" to Vector3f(8f, 3.2f, -35f),
    )
}

internal fun tiles(area: Area, holes: List<Area>): List<Area> {
    val zs = (listOf(area.south, area.north) + holes.flatMap { listOf(it.south, it.north) })
        .filter { it in area.south..area.north }.distinct().sorted()
    return zs.zipWithNext().flatMap { (south, north) ->
        val row = holes.filter { it.south < north && it.north > south }.sortedBy(Area::west)
        val edges = listOf(area.west) + row.flatMap { listOf(it.west, it.east) } + area.east
        edges.chunked(2).filter { (west, east) -> east > west }.map { (west, east) -> Area(west, east, south, north) }
    }
}
