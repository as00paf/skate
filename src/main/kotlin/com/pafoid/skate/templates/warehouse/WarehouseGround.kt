package com.pafoid.skate.templates.warehouse

import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.templates.warehouse.WarehouseLayout.BASIN
import com.pafoid.skate.templates.warehouse.WarehouseLayout.DOOR
import com.pafoid.skate.templates.warehouse.WarehouseLayout.HALL
import com.pafoid.skate.templates.warehouse.WarehouseLayout.PARK
import com.pafoid.skate.templates.warehouse.WarehouseLayout.RIDGE
import com.pafoid.skate.templates.warehouse.WarehouseLayout.TRAIL_PATCHES
import com.pafoid.skate.templates.warehouse.WarehouseLayout.WALL
import com.pafoid.skate.templates.warehouse.WarehouseLayout.YARD
import com.pafoid.skate.templates.warehouse.WarehouseWalls.slope
import com.pafoid.skate.templates.warehouse.WarehouseWalls.slopes
import org.joml.Vector3f
import org.joml.Vector3fc

internal object WarehouseGround {
    private const val GROUND_DEPTH = 1f
    private const val BOUND_DEPTH = 1f
    private const val FENCE_BOUND = 14f
    private val WHITE: Vector3fc = Vector3f(1f)

    val HALL_GROUND = tiles(HALL, listOf(PARK, TRAIL_PATCHES))
    val YARD_GROUND = tiles(YARD, listOf(BASIN))

    fun SolidMesh.ground(tile: Area) =
        box(Vector3f(tile.west, -GROUND_DEPTH, tile.south), Vector3f(tile.east, 0f, tile.north), WHITE)

    fun groundCollider(tile: Area) = BoxCollider3D(
        Vector3f((tile.east - tile.west) / 2f, GROUND_DEPTH / 2f, (tile.north - tile.south) / 2f),
        Vector3f((tile.west + tile.east) / 2f, -GROUND_DEPTH / 2f, (tile.south + tile.north) / 2f),
    )

    fun SolidMesh.bounds() {
        val top = RIDGE + 1f
        block(Vector3f(HALL.west - BOUND_DEPTH, -1f, HALL.south - WALL), Vector3f(HALL.west, top, HALL.north + 1f))
        block(Vector3f(HALL.east, -1f, HALL.south - WALL), Vector3f(HALL.east + BOUND_DEPTH, top, HALL.north + 1f))
        block(Vector3f(HALL.west, -1f, HALL.north), Vector3f(HALL.east, top, HALL.north + BOUND_DEPTH))
        tiles(Area(HALL.west, HALL.east, 0f, FENCE_BOUND), listOf(DOOR)).forEach {
            block(Vector3f(it.west, it.south, HALL.south - WALL), Vector3f(it.east, it.north, HALL.south))
        }
        for (eave in slopes) {
            block(Vector3f(HALL.west, 0f, 0f), Vector3f(HALL.east, BOUND_DEPTH, 1f), slope(eave))
        }
        val north = HALL.south - WALL
        block(
            Vector3f(YARD.west - 1f, -1f, YARD.south - 1f), Vector3f(YARD.east + 1f, FENCE_BOUND, YARD.south),
        )
        block(Vector3f(YARD.west - 1f, -1f, YARD.south), Vector3f(YARD.west, FENCE_BOUND, north))
        block(Vector3f(YARD.east, -1f, YARD.south), Vector3f(YARD.east + 1f, FENCE_BOUND, north))
    }
}
