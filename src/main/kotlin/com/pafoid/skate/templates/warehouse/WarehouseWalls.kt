package com.pafoid.skate.templates.warehouse

import com.pafoid.skate.templates.warehouse.WarehouseLayout.DOOR
import com.pafoid.skate.templates.warehouse.WarehouseLayout.EAVES
import com.pafoid.skate.templates.warehouse.WarehouseLayout.FENCE_HEIGHT
import com.pafoid.skate.templates.warehouse.WarehouseLayout.HALL
import com.pafoid.skate.templates.warehouse.WarehouseLayout.RIDGE
import com.pafoid.skate.templates.warehouse.WarehouseLayout.RIDGE_Z
import com.pafoid.skate.templates.warehouse.WarehouseLayout.WALL
import com.pafoid.skate.templates.warehouse.WarehouseLayout.WINDOW_BAYS
import com.pafoid.skate.templates.warehouse.WarehouseLayout.YARD
import org.joml.Vector3f
import org.joml.Vector3fc

internal object WarehouseWalls {
    private const val PLINTH = 1.2f
    private const val PANE = 0.03f
    private const val FENCE = 0.2f

    private val SHEET: Vector3fc = Vector3f(0.62f, 0.72f, 0.78f)
    private val ROOF: Vector3fc = Vector3f(0.5f, 0.55f, 0.6f)
    private val WHITE: Vector3fc = Vector3f(1f)
    private val PLINTH_PAINT: Vector3fc = Vector3f(0.72f, 0.78f, 0.8f)
    private val CLADDING: Vector3fc = Vector3f(0.75f, 0.24f, 0.13f)
    private val DOOR_LEAF: Vector3fc = Vector3f(0.18f, 0.36f, 0.5f)

    private val WINDOW_Y = 4.7f to 6.5f
    private const val WINDOW_HALF = 2.4f
    private val SIDE_WINDOWS = listOf(-14f, -4f, 8f, 18f)

    private val skylights = WINDOW_BAYS.map { Area(it - 1.2f, it + 1.2f, 0.25f, 0.75f) }
    val slopes = listOf(HALL.south - 0.3f, HALL.north + 0.3f)

    fun windows(centers: List<Float>) =
        centers.map { Area(it - WINDOW_HALF, it + WINDOW_HALF, WINDOW_Y.first, WINDOW_Y.second) }

    private fun SolidMesh.wall(area: Area, color: Vector3fc, from: Float, to: Float, alongZ: Boolean) {
        val low = if (alongZ) Vector3f(from, area.south, area.west) else Vector3f(area.west, area.south, from)
        val high = if (alongZ) Vector3f(to, area.north, area.east) else Vector3f(area.east, area.north, to)
        box(low, high, color)
    }

    private fun SolidMesh.outerWalls(low: Float, high: Float, color: Vector3fc, holes: Boolean) {
        fun openings(centers: List<Float>) = if (holes) windows(centers) else emptyList()
        tiles(Area(HALL.west - WALL, HALL.east + WALL, low, high), openings(WINDOW_BAYS))
            .forEach { wall(it, color, HALL.north, HALL.north + WALL, alongZ = false) }
        tiles(Area(HALL.south, HALL.north, low, high), openings(SIDE_WINDOWS)).forEach {
            wall(it, color, HALL.west - WALL, HALL.west, alongZ = true)
            wall(it, color, HALL.east, HALL.east + WALL, alongZ = true)
        }
        tiles(Area(HALL.west - WALL, HALL.east + WALL, low, high), listOf(DOOR))
            .forEach { wall(it, color, HALL.south - WALL / 2f, HALL.south, alongZ = false) }
    }

    fun SolidMesh.plinth() = outerWalls(-0.2f, PLINTH, PLINTH_PAINT, holes = false)

    fun SolidMesh.sheeting() {
        outerWalls(PLINTH, EAVES, SHEET, holes = true)
        for (x in listOf(HALL.west - WALL, HALL.east)) {
            val gable = listOf(
                Vector3f(0f, EAVES, HALL.south), Vector3f(0f, EAVES, HALL.north), Vector3f(0f, RIDGE, RIDGE_Z),
            )
            for ((offset, side) in listOf(0f to -1f, WALL to 1f)) {
                mesh.face(SHEET, Vector3f(side, 0f, 0f), gable.map { Vector3f(it).add(x + offset, 0f, 0f) })
            }
        }
        for (eave in slopes) {
            tiles(Area(HALL.west - WALL, HALL.east + WALL, 0f, 1f), skylights).forEach {
                box(Vector3f(it.west, 0f, it.south), Vector3f(it.east, 0.2f, it.north), ROOF, place = slope(eave))
            }
        }
    }

    fun slope(eave: Float): (Vector3f) -> Vector3f = { p ->
        Vector3f(p.x, EAVES + (RIDGE - EAVES) * p.z + p.y, eave + (RIDGE_Z - eave) * p.z)
    }

    fun SolidMesh.glass() {
        for (hole in windows(WINDOW_BAYS)) {
            val z = HALL.north + WALL / 2f
            wall(hole, WHITE, z, z + PANE, alongZ = false)
        }
        for (hole in windows(SIDE_WINDOWS)) for (x in listOf(HALL.west - WALL / 2f, HALL.east + WALL / 2f)) {
            wall(hole, WHITE, x, x + PANE, alongZ = true)
        }
        for (eave in slopes) for (hole in skylights) {
            box(Vector3f(hole.west, 0.08f, hole.south), Vector3f(hole.east, 0.08f + PANE, hole.north), WHITE,
                place = slope(eave))
        }
    }

    fun SolidMesh.fence() {
        for ((low, high) in listOf(
            Vector3f(YARD.west - FENCE, -0.2f, YARD.south - FENCE) to Vector3f(YARD.east + FENCE, 0f, YARD.south),
            Vector3f(YARD.west - FENCE, -0.2f, YARD.south) to Vector3f(YARD.west, 0f, YARD.north - WALL),
            Vector3f(YARD.east, -0.2f, YARD.south) to Vector3f(YARD.east + FENCE, 0f, YARD.north - WALL),
        )) {
            box(low, Vector3f(high.x, FENCE_HEIGHT, high.z), WHITE)
            box(
                Vector3f(low.x - 0.06f, FENCE_HEIGHT, low.z - 0.06f),
                Vector3f(high.x + 0.06f, FENCE_HEIGHT + 0.12f, high.z + 0.06f), PLINTH_PAINT,
            )
        }
    }

    fun SolidMesh.cladding() {
        val face = HALL.south - WALL
        tiles(Area(YARD.west - FENCE, YARD.east + FENCE, 0f, EAVES), listOf(DOOR))
            .forEach { wall(it, CLADDING, face, face + WALL / 2f, alongZ = false) }
        for ((west, east) in listOf(YARD.west + 0.2f to DOOR.west - 0.1f, DOOR.east + 0.1f to YARD.east - 0.2f)) {
            box(Vector3f(west, 0.06f, face - 0.14f), Vector3f(east, DOOR.north, face - 0.02f), DOOR_LEAF, solid = true)
        }
    }
}
